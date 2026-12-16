package com.laplet.os;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

public class LapletActivity extends Activity {

    private static final String PREFS = "laplet_cfg";
    private static final String MODE_LAPLET = "laplet";
    private static final String MODE_ISLAND = "island";
    private static final String MODE_TV     = "tv";
    private static final String MODE_KIOSK  = "kiosk";
    private static final String ADMIN_PIN   = "1234";

    private LinearLayout rootLayout;
    private LinearLayout mainCardArea;
    private LinearLayout terminalWindow;
    private LinearLayout filesWindow;
    private LinearLayout notesWindow;

    private ScrollView termScroll;
    private TextView termOutput;
    private EditText termInput;
    private ScrollView filesScroll;
    private LinearLayout filesList;
    private TextView filesPathLabel;
    private EditText notesEditor;
    private TextView clockView;

    private String currentMode = MODE_LAPLET;
    private File currentDir;
    private final StringBuilder termBuffer = new StringBuilder();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable clockTick = new Runnable() {
        @Override public void run() {
            if (clockView != null) {
                clockView.setText(new SimpleDateFormat("HH:mm", Locale.US).format(new Date()));
            }
            ui.postDelayed(this, 15000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{
                    "android.permission.WRITE_EXTERNAL_STORAGE",
                    "android.permission.READ_EXTERNAL_STORAGE"
            }, 1);
        }

        currentDir = resolveWritableDir();
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        currentMode = sp.getString("mode", MODE_LAPLET);

        applyIntentMode(getIntent());
        renderActiveMode();
        ui.post(clockTick);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (applyIntentMode(intent)) {
            renderActiveMode();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveNotes();
    }

    private boolean applyIntentMode(Intent intent) {
        if (intent != null && intent.hasExtra("mode")) {
            String m = intent.getStringExtra("mode");
            if (MODE_LAPLET.equals(m) || MODE_ISLAND.equals(m) || MODE_TV.equals(m) || MODE_KIOSK.equals(m)) {
                setMode(m, false);
                return true;
            }
        }
        return false;
    }

    private void setMode(String mode, boolean rerender) {
        saveNotes();
        currentMode = mode;
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString("mode", mode).apply();
        if (rerender) renderActiveMode();
    }

    private File resolveWritableDir() {
        File pub = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        if (pub != null && (pub.exists() || pub.mkdirs()) && pub.canWrite()) return pub;
        File appDl = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        return (appDl != null) ? appDl : getFilesDir();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable pillBg(String hex, int radiusDp, String strokeHex) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(hex));
        gd.setCornerRadius(dp(radiusDp));
        if (strokeHex != null) {
            gd.setStroke(dp(1), Color.parseColor(strokeHex));
        }
        return gd;
    }

    private void renderActiveMode() {
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(Color.parseColor("#0B1120"));

        if (MODE_TV.equals(currentMode)) {
            buildTvLayout(rootLayout);
        } else if (MODE_KIOSK.equals(currentMode)) {
            buildKioskLayout(rootLayout);
        } else if (MODE_ISLAND.equals(currentMode)) {
            buildDesktopShell(rootLayout, true);
        } else {
            buildDesktopShell(rootLayout, false);
        }
        setContentView(rootLayout);
    }

    // --- LORDOS-INSPIRED DESKTOP WORKSPACE (Dock or Top Island) ---
    private void buildDesktopShell(LinearLayout root, boolean topIsland) {
        if (topIsland) {
            root.addView(buildDockBar(true), new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(48)));
        }

        LinearLayout workspace = new LinearLayout(this);
        workspace.setOrientation(LinearLayout.HORIZONTAL);
        workspace.setPadding(dp(10), dp(10), dp(10), dp(10));
        root.addView(workspace, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Left Launcher Rail (compact, clean app tiles)
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setPadding(0, 0, dp(10), 0);

        rail.addView(makeTile("Browser", "#2563EB", 46, new View.OnClickListener() {
            @Override public void onClick(View v) { openBrowser("https://duckduckgo.com"); }
        }));
        rail.addView(makeTile("Files", "#D97706", 46, new View.OnClickListener() {
            @Override public void onClick(View v) { openPanel("files"); }
        }));
        rail.addView(makeTile("Notes", "#059669", 46, new View.OnClickListener() {
            @Override public void onClick(View v) { openPanel("notes"); }
        }));
        rail.addView(makeTile("All Apps", "#7C3AED", 46, new View.OnClickListener() {
            @Override public void onClick(View v) { showStartMenu(); }
        }));
        workspace.addView(rail, new LinearLayout.LayoutParams(dp(96), LinearLayout.LayoutParams.MATCH_PARENT));

        // Right Workspace Area: Clean Home Overview + Optional Panels (Files / Notes / Terminal)
        LinearLayout rightPane = new LinearLayout(this);
        rightPane.setOrientation(LinearLayout.VERTICAL);

        mainCardArea = buildDesktopHomeCard();
        rightPane.addView(mainCardArea, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        filesWindow = buildFilesWindow();
        filesWindow.setVisibility(View.GONE);
        rightPane.addView(filesWindow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        notesWindow = buildNotesWindow();
        notesWindow.setVisibility(View.GONE);
        rightPane.addView(notesWindow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // Terminal starts HIDDEN so it doesn't hijack the screen
        terminalWindow = buildTerminalWindow();
        terminalWindow.setVisibility(View.GONE);
        rightPane.addView(terminalWindow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        workspace.addView(rightPane, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));

        if (!topIsland) {
            root.addView(buildDockBar(false), new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(46)));
        }
    }

    private LinearLayout buildDesktopHomeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(pillBg("#111827", 12, "#1E293B"));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));

        TextView header = new TextView(this);
        header.setText("LAPLET DESKTOP  •  " + currentMode.toUpperCase(Locale.US));
        header.setTextColor(Color.parseColor("#38BDF8"));
        header.setTypeface(Typeface.DEFAULT_BOLD);
        header.setTextSize(14);
        card.addView(header);

        TextView sub = new TextView(this);
        sub.setText("Device: " + Build.MODEL + " (Android " + Build.VERSION.RELEASE + " / SDK " + Build.VERSION.SDK_INT + ")\n"
                + "Quick workspace ready—open Browser, Files, Notes, or tap TERM when you want the shell.");
        sub.setTextColor(Color.parseColor("#94A3B8"));
        sub.setTextSize(12);
        sub.setPadding(0, dp(4), 0, dp(12));
        card.addView(sub);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.addView(makeQuickCard("Open Browser", "#1D4ED8", new View.OnClickListener() {
            @Override public void onClick(View v) { openBrowser("https://duckduckgo.com"); }
        }));
        row1.addView(makeQuickCard("File Manager", "#B45309", new View.OnClickListener() {
            @Override public void onClick(View v) { openPanel("files"); }
        }));
        card.addView(row1);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.addView(makeQuickCard("Quick Notes", "#047857", new View.OnClickListener() {
            @Override public void onClick(View v) { openPanel("notes"); }
        }));
        row2.addView(makeQuickCard("Shell Terminal", "#334155", new View.OnClickListener() {
            @Override public void onClick(View v) { openPanel("term"); }
        }));
        card.addView(row2);

        return card;
    }

    private LinearLayout buildDockBar(boolean isTop) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Color.parseColor(isTop ? "#0F172A" : "#020617"));
        bar.setPadding(dp(8), dp(4), dp(10), dp(4));

        bar.addView(makeBarBtn("START", "#2563EB", new View.OnClickListener() {
            @Override public void onClick(View v) { showStartMenu(); }
        }));
        bar.addView(makeBarBtn("HOME", "#1E293B", new View.OnClickListener() {
            @Override public void onClick(View v) { openPanel("home"); }
        }));
        bar.addView(makeBarBtn("FILES", "#1E293B", new View.OnClickListener() {
            @Override public void onClick(View v) { openPanel("files"); }
        }));
        bar.addView(makeBarBtn("NOTES", "#1E293B", new View.OnClickListener() {
            @Override public void onClick(View v) { openPanel("notes"); }
        }));
        bar.addView(makeBarBtn("TERM", "#15803D", new View.OnClickListener() {
            @Override public void onClick(View v) { openPanel("term"); }
        }));
        bar.addView(makeBarBtn("STYLE", "#0F766E", new View.OnClickListener() {
            @Override public void onClick(View v) { showModePicker(); }
        }));
        bar.addView(makeBarBtn("EXIT", "#991B1B", new View.OnClickListener() {
            @Override public void onClick(View v) { exitToStockLauncher(); }
        }));

        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        clockView = makeClockView();
        bar.addView(clockView);
        return bar;
    }

    private void openPanel(String target) {
        saveNotes();
        if (mainCardArea != null) mainCardArea.setVisibility(View.GONE);
        if (filesWindow != null) filesWindow.setVisibility(View.GONE);
        if (notesWindow != null) notesWindow.setVisibility(View.GONE);
        if (terminalWindow != null) terminalWindow.setVisibility(View.GONE);

        if ("files".equals(target) && filesWindow != null) {
            filesWindow.setVisibility(View.VISIBLE);
            refreshFileList(currentDir);
        } else if ("notes".equals(target) && notesWindow != null) {
            notesWindow.setVisibility(View.VISIBLE);
            loadNotes();
        } else if ("term".equals(target) && terminalWindow != null) {
            terminalWindow.setVisibility(View.VISIBLE);
        } else if (mainCardArea != null) {
            mainCardArea.setVisibility(View.VISIBLE);
        }
    }

    // --- CLICKABLE FILE MANAGER PANEL ---
    private LinearLayout buildFilesWindow() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(pillBg("#0F172A", 12, "#334155"));
        box.setPadding(dp(10), dp(8), dp(10), dp(8));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        filesPathLabel = new TextView(this);
        filesPathLabel.setTextColor(Color.parseColor("#FBBF24"));
        filesPathLabel.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        filesPathLabel.setTextSize(12);
        top.addView(filesPathLabel, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        top.addView(makeBarBtn("UP", "#334155", new View.OnClickListener() {
            @Override public void onClick(View v) {
                File parent = currentDir.getParentFile();
                if (parent != null && parent.canRead()) {
                    currentDir = parent;
                    refreshFileList(currentDir);
                }
            }
        }));
        top.addView(makeBarBtn("CLOSE", "#7F1D1D", new View.OnClickListener() {
            @Override public void onClick(View v) { openPanel("home"); }
        }));
        box.addView(top);

        filesScroll = new ScrollView(this);
        filesList = new LinearLayout(this);
        filesList.setOrientation(LinearLayout.VERTICAL);
        filesList.setPadding(0, dp(6), 0, 0);
        filesScroll.addView(filesList);
        box.addView(filesScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        return box;
    }

    private void refreshFileList(File dir) {
        if (filesList == null || filesPathLabel == null) return;
        filesPathLabel.setText(dir.getAbsolutePath());
        filesList.removeAllViews();

        File[] items = dir.listFiles();
        if (items == null || items.length == 0) {
            TextView empty = new TextView(this);
            empty.setText("(empty or unreadable folder)");
            empty.setTextColor(Color.parseColor("#94A3B8"));
            empty.setPadding(dp(4), dp(8), dp(4), dp(8));
            filesList.addView(empty);
            return;
        }

        List<File> sorted = new ArrayList<File>();
        Collections.addAll(sorted, items);
        Collections.sort(sorted, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });

        for (final File f : sorted) {
            Button row = new Button(this);
            String prefix = f.isDirectory() ? "[DIR] " : "[FILE] ";
            row.setText(prefix + f.getName());
            row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            row.setTextColor(f.isDirectory() ? Color.parseColor("#38BDF8") : Color.parseColor("#E2E8F0"));
            row.setBackgroundColor(Color.parseColor("#1E293B"));
            row.setTextSize(12);
            row.setPadding(dp(10), dp(6), dp(10), dp(6));
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (f.isDirectory()) {
                        currentDir = f;
                        refreshFileList(currentDir);
                    } else if (f.getName().toLowerCase(Locale.US).endsWith(".apk")) {
                        installApkUniversal(f);
                    } else {
                        Toast.makeText(LapletActivity.this, f.getName() + " (" + (f.length() / 1024) + " KB)", Toast.LENGTH_SHORT).show();
                    }
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, dp(4));
            filesList.addView(row, lp);
        }
    }

    // --- SCRATCHPAD / NOTES PANEL ---
    private LinearLayout buildNotesWindow() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(pillBg("#0F172A", 12, "#334155"));
        box.setPadding(dp(10), dp(8), dp(10), dp(8));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("LAPLET SCRATCHPAD");
        title.setTextColor(Color.parseColor("#34D399"));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextSize(13);
        top.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        top.addView(makeBarBtn("SAVE", "#047857", new View.OnClickListener() {
            @Override public void onClick(View v) {
                saveNotes();
                Toast.makeText(LapletActivity.this, "Notes saved", Toast.LENGTH_SHORT).show();
            }
        }));
        top.addView(makeBarBtn("CLOSE", "#7F1D1D", new View.OnClickListener() {
            @Override public void onClick(View v) { openPanel("home"); }
        }));
        box.addView(top);

        notesEditor = new EditText(this);
        notesEditor.setHint("Jot down notes, ideas, or commands...");
        notesEditor.setHintTextColor(Color.parseColor("#64748B"));
        notesEditor.setTextColor(Color.WHITE);
        notesEditor.setBackgroundColor(Color.parseColor("#111827"));
        notesEditor.setGravity(Gravity.TOP | Gravity.START);
        notesEditor.setTextSize(13);
        notesEditor.setPadding(dp(8), dp(8), dp(8), dp(8));
        box.addView(notesEditor, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        return box;
    }

    private void saveNotes() {
        if (notesEditor != null) {
            getSharedPreferences(PREFS, MODE_PRIVATE)
                    .edit()
                    .putString("scratchpad", notesEditor.getText().toString())
                    .apply();
        }
    }

    private void loadNotes() {
        if (notesEditor != null) {
            String saved = getSharedPreferences(PREFS, MODE_PRIVATE).getString("scratchpad", "");
            notesEditor.setText(saved);
        }
    }

    // --- TV BOX MODE ---
    private void buildTvLayout(LinearLayout root) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), dp(16), dp(20), dp(8));

        TextView title = new TextView(this);
        title.setText("LAPLET TV");
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        clockView = makeClockView();
        clockView.setTextSize(20);
        header.addView(clockView);
        root.addView(header);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(dp(20), dp(16), dp(20), dp(16));

        row.addView(makeTvCard("WATCH WEB", "#DC2626", new View.OnClickListener() {
            @Override public void onClick(View v) { openBrowser("https://m.youtube.com"); }
        }));
        row.addView(makeTvCard("ALL APPS", "#2563EB", new View.OnClickListener() {
            @Override public void onClick(View v) { showStartMenu(); }
        }));
        row.addView(makeTvCard("SWITCH STYLE", "#0F766E", new View.OnClickListener() {
            @Override public void onClick(View v) { showModePicker(); }
        }));
        root.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
    }

    // --- ACADEME / WORK KIOSK MODE ---
    private void buildKioskLayout(LinearLayout root) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(24), dp(24), dp(24), dp(24));

        TextView banner = new TextView(this);
        banner.setText("WORK & ACADEME STATION");
        banner.setTextColor(Color.parseColor("#38BDF8"));
        banner.setTextSize(20);
        banner.setTypeface(Typeface.DEFAULT_BOLD);
        banner.setPadding(0, 0, 0, dp(20));
        box.addView(banner);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.addView(makeTvCard("STUDY / WORK WEB", "#2563EB", new View.OnClickListener() {
            @Override public void onClick(View v) { openBrowser("https://duckduckgo.com"); }
        }));
        row.addView(makeTvCard("ADMIN UNLOCK", "#334155", new View.OnClickListener() {
            @Override public void onClick(View v) { promptAdminPin(); }
        }));
        box.addView(row);

        root.addView(box, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        clockView = null;
    }

    private void showModePicker() {
        final String[] labels = {
                "Laplet Dock (Bottom Bar)",
                "LordOS Island (Top Bar)",
                "TV Box Mode",
                "Work / Academe Kiosk",
                "Return to Stock Android"
        };
        new AlertDialog.Builder(this)
                .setTitle("Switch Layout / Mode")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 0) setMode(MODE_LAPLET, true);
                        else if (which == 1) setMode(MODE_ISLAND, true);
                        else if (which == 2) setMode(MODE_TV, true);
                        else if (which == 3) setMode(MODE_KIOSK, true);
                        else exitToStockLauncher();
                    }
                }).show();
    }

    private void promptAdminPin() {
        final EditText pin = new EditText(this);
        pin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        new AlertDialog.Builder(this)
                .setTitle("Enter Admin PIN")
                .setView(pin)
                .setPositiveButton("Unlock", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        if (ADMIN_PIN.equals(pin.getText().toString().trim())) {
                            showModePicker();
                        } else {
                            Toast.makeText(LapletActivity.this, "Wrong PIN", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // --- TERMINAL WINDOW (Hidden until opened) ---
    private LinearLayout buildTerminalWindow() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(pillBg("#0A0D12", 12, "#1E293B"));
        box.setPadding(dp(8), dp(6), dp(8), dp(6));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(Color.parseColor("#1E293B"));
        top.setPadding(dp(6), dp(4), dp(6), dp(4));

        TextView titleBar = new TextView(this);
        titleBar.setText(" laplet@shell  | SDK " + Build.VERSION.SDK_INT + " | " + Build.CPU_ABI);
        titleBar.setTextColor(Color.parseColor("#4ADE80"));
        titleBar.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        titleBar.setTextSize(11);
        top.addView(titleBar, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        top.addView(makeBarBtn("HIDE", "#334155", new View.OnClickListener() {
            @Override public void onClick(View v) { openPanel("home"); }
        }));
        box.addView(top);

        termScroll = new ScrollView(this);
        termOutput = new TextView(this);
        termOutput.setTextColor(Color.parseColor("#E2E8F0"));
        termOutput.setTypeface(Typeface.MONOSPACE);
        termOutput.setTextSize(12);
        termOutput.setPadding(dp(4), dp(6), dp(4), dp(6));
        if (termBuffer.length() == 0) {
            termBuffer.append("Laplet Shell v0.3 | Dir: ")
                    .append(currentDir.getAbsolutePath())
                    .append("\nBuilt-ins: get <url> [name], install <apk>, web <url>, mode <laplet|island|tv|kiosk>, cd, clear, help\n\n");
        }
        termOutput.setText(termBuffer.toString());
        termScroll.addView(termOutput);
        box.addView(termScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout cmdRow = new LinearLayout(this);
        cmdRow.setOrientation(LinearLayout.HORIZONTAL);
        cmdRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView prompt = new TextView(this);
        prompt.setText("$ ");
        prompt.setTextColor(Color.parseColor("#4ADE80"));
        prompt.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        cmdRow.addView(prompt);

        termInput = new EditText(this);
        termInput.setTextColor(Color.WHITE);
        termInput.setHint("get https://... | help");
        termInput.setHintTextColor(Color.parseColor("#64748B"));
        termInput.setTypeface(Typeface.MONOSPACE);
        termInput.setTextSize(13);
        termInput.setSingleLine(true);
        termInput.setImeOptions(EditorInfo.IME_ACTION_GO);
        termInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    submitInput();
                    return true;
                }
                return false;
            }
        });
        cmdRow.addView(termInput, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        cmdRow.addView(makeBarBtn("RUN", "#16A34A", new View.OnClickListener() {
            @Override public void onClick(View v) { submitInput(); }
        }));

        box.addView(cmdRow);
        return box;
    }

    private void submitInput() {
        String cmd = termInput.getText().toString().trim();
        termInput.setText("");
        if (!cmd.isEmpty()) runCommand(cmd);
    }

    private void runCommand(final String raw) {
        appendTerm("$ " + raw + "\n");
        final String[] parts = raw.split("\\s+");
        final String bin = parts[0].toLowerCase(Locale.US);

        if (bin.equals("clear")) {
            termBuffer.setLength(0);
            if (termOutput != null) termOutput.setText("");
            return;
        }
        if (bin.equals("help")) {
            appendTerm("Commands:\n"
                    + "  get <url> [name]              - Download file (aliases: curl, wget)\n"
                    + "  install <apk>                 - Install APK (Android 4.4 to 15+)\n"
                    + "  web <url>                     - Open URL in browser\n"
                    + "  mode <laplet|island|tv|kiosk> - Switch layout/mode live\n"
                    + "  cd <path>                     - Change folder\n"
                    + "  <shell cmd>                   - Run via /system/bin/sh\n");
            return;
        }
        if (bin.equals("mode") && parts.length > 1) {
            String m = parts[1].toLowerCase(Locale.US);
            if (MODE_LAPLET.equals(m) || MODE_ISLAND.equals(m) || MODE_TV.equals(m) || MODE_KIOSK.equals(m)) {
                setMode(m, true);
            } else {
                appendTerm("Modes: laplet, island, tv, kiosk\n");
            }
            return;
        }
        if (bin.equals("cd")) {
            File target = (parts.length < 2) ? resolveWritableDir()
                    : (parts[1].startsWith("/") ? new File(parts[1]) : new File(currentDir, parts[1]));
            try {
                target = target.getCanonicalFile();
                if (target.isDirectory()) {
                    currentDir = target;
                    appendTerm("Dir: " + currentDir.getAbsolutePath() + "\n");
                } else {
                    appendTerm("Not a directory: " + target.getAbsolutePath() + "\n");
                }
            } catch (IOException e) {
                appendTerm("Error: " + e.getMessage() + "\n");
            }
            return;
        }
        if (bin.equals("web")) {
            openBrowser(parts.length > 1 ? parts[1] : "https://duckduckgo.com");
            return;
        }
        if (bin.equals("install")) {
            if (parts.length < 2) { appendTerm("Usage: install <file.apk>\n"); return; }
            File apk = parts[1].startsWith("/") ? new File(parts[1]) : new File(currentDir, parts[1]);
            if (!apk.exists()) { appendTerm("Not found: " + apk.getAbsolutePath() + "\n"); return; }
            installApkUniversal(apk);
            return;
        }
        if (bin.equals("get") || bin.equals("wget") || bin.equals("curl")) {
            String urlStr = null, outName = null;
            for (int i = 1; i < parts.length; i++) {
                if (parts[i].startsWith("http://") || parts[i].startsWith("https://")) urlStr = parts[i];
                else if (!parts[i].startsWith("-")) outName = parts[i];
            }
            if (urlStr == null) { appendTerm("Usage: get https://example.com/file [name]\n"); return; }
            downloadFile(urlStr, outName);
            return;
        }

        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    ProcessBuilder pb = new ProcessBuilder("/system/bin/sh", "-c", raw);
                    pb.directory(currentDir);
                    pb.redirectErrorStream(true);
                    Process p = pb.start();
                    BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()));
                    String line;
                    while ((line = br.readLine()) != null) appendTerm(line + "\n");
                    p.waitFor();
                } catch (Exception e) {
                    appendTerm("Shell error: " + e.getMessage() + "\n");
                }
            }
        }).start();
    }

    private void installApkUniversal(File apk) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        Uri apkUri;
        if (Build.VERSION.SDK_INT >= 24) {
            apkUri = new Uri.Builder()
                    .scheme("content")
                    .authority("com.laplet.os.files")
                    .path(apk.getAbsolutePath())
                    .build();
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            apkUri = Uri.fromFile(apk);
        }
        intent.setDataAndType(apkUri, "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (Exception e) {
            appendTerm("Install error: " + e.getMessage() + "\n");
        }
    }

    private void downloadFile(final String urlStr, final String customName) {
        new Thread(new Runnable() {
            @Override public void run() {
                HttpURLConnection conn = null;
                try {
                    appendTerm("Connecting: " + urlStr + "\n");
                    URL url = new URL(urlStr);
                    conn = (HttpURLConnection) url.openConnection();
                    conn.setInstanceFollowRedirects(true);
                    conn.setConnectTimeout(15000);
                    conn.setReadTimeout(30000);
                    conn.setRequestProperty("User-Agent", "LapletOS/0.3");

                    if (conn instanceof HttpsURLConnection && Build.VERSION.SDK_INT < 21) {
                        SSLContext sc = SSLContext.getInstance("TLSv1.2");
                        sc.init(null, null, null);
                        ((HttpsURLConnection) conn).setSSLSocketFactory(new Tls12SocketFactory(sc.getSocketFactory()));
                    }

                    int code = conn.getResponseCode();
                    if (code >= 300 && code < 400) {
                        String loc = conn.getHeaderField("Location");
                        if (loc != null) { downloadFile(loc, customName); return; }
                    }
                    if (code != 200) { appendTerm("HTTP error: " + code + "\n"); return; }

                    String name = customName;
                    if (name == null || name.isEmpty()) {
                        String path = url.getPath();
                        int slash = path.lastIndexOf('/');
                        name = (slash >= 0 && slash < path.length() - 1) ? path.substring(slash + 1) : "download.bin";
                    }
                    File outFile = new File(currentDir, name);
                    InputStream in = conn.getInputStream();
                    FileOutputStream out = new FileOutputStream(outFile);
                    byte[] buf = new byte[8192];
                    long total = 0;
                    int n;
                    while ((n = in.read(buf)) != -1) { out.write(buf, 0, n); total += n; }
                    out.close();
                    in.close();
                    appendTerm("Saved: " + outFile.getAbsolutePath() + " (" + (total / 1024) + " KB)\n");
                } catch (Exception e) {
                    appendTerm("Download failed: " + e.getMessage() + "\n");
                } finally {
                    if (conn != null) conn.disconnect();
                }
            }
        }).start();
    }

    private void openBrowser(String url) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://" + url;
        String[] preferred = {"mark.via.gp", "mark.via", "org.mozilla.firefox", "com.android.chrome"};
        PackageManager pm = getPackageManager();
        for (String pkg : preferred) {
            try {
                pm.getPackageInfo(pkg, 0);
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                i.setPackage(pkg);
                startActivity(i);
                return;
            } catch (Exception ignored) {}
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "No browser installed", Toast.LENGTH_SHORT).show();
        }
    }

    private void showStartMenu() {
        final PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN, null);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        final List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);
        Collections.sort(apps, new Comparator<ResolveInfo>() {
            @Override public int compare(ResolveInfo a, ResolveInfo b) {
                return a.loadLabel(pm).toString().compareToIgnoreCase(b.loadLabel(pm).toString());
            }
        });
        final String[] names = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) names[i] = apps.get(i).loadLabel(pm).toString();

        new AlertDialog.Builder(this)
                .setTitle("All Apps")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        Intent launch = pm.getLaunchIntentForPackage(apps.get(which).activityInfo.packageName);
                        if (launch != null) startActivity(launch);
                    }
                }).show();
    }

    private void exitToStockLauncher() {
        saveNotes();
        PackageManager pm = getPackageManager();
        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        List<ResolveInfo> homes = pm.queryIntentActivities(home, 0);
        for (ResolveInfo r : homes) {
            if (!getPackageName().equals(r.activityInfo.packageName)) {
                Intent sw = new Intent(Intent.ACTION_MAIN);
                sw.addCategory(Intent.CATEGORY_HOME);
                sw.setComponent(new ComponentName(r.activityInfo.packageName, r.activityInfo.name));
                startActivity(sw);
                return;
            }
        }
        Toast.makeText(this, "No stock launcher found", Toast.LENGTH_SHORT).show();
    }

    private void appendTerm(final String text) {
        termBuffer.append(text);
        ui.post(new Runnable() {
            @Override public void run() {
                if (termOutput != null) {
                    termOutput.append(text);
                    termScroll.post(new Runnable() {
                        @Override public void run() { termScroll.fullScroll(View.FOCUS_DOWN); }
                    });
                }
            }
        });
    }

    private TextView makeClockView() {
        TextView tv = new TextView(this);
        tv.setTextColor(Color.WHITE);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tv.setTextSize(13);
        tv.setText(new SimpleDateFormat("HH:mm", Locale.US).format(new Date()));
        return tv;
    }

    private Button makeTile(String label, String hex, int heightDp, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(11);
        b.setFocusable(true);
        b.setBackground(pillBg(hex, 8, null));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(heightDp));
        lp.setMargins(0, 0, 0, dp(8));
        b.setLayoutParams(lp);
        return b;
    }

    private Button makeQuickCard(String label, String hex, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(13);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setFocusable(true);
        b.setBackground(pillBg(hex, 10, null));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, dp(64), 1f);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    private Button makeTvCard(String label, String hex, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setFocusable(true);
        b.setBackground(pillBg(hex, 12, null));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(180), dp(120));
        lp.setMargins(dp(10), dp(10), dp(10), dp(10));
        b.setLayoutParams(lp);
        return b;
    }

    private Button makeBarBtn(String label, String hex, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(10);
        b.setFocusable(true);
        b.setBackground(pillBg(hex, 6, null));
        b.setPadding(dp(8), dp(2), dp(8), dp(2));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT);
        lp.setMargins(0, 0, dp(5), 0);
        b.setLayoutParams(lp);
        return b;
    }

    @Override public void onBackPressed() {}

    private static class Tls12SocketFactory extends SSLSocketFactory {
        private final SSLSocketFactory d;
        Tls12SocketFactory(SSLSocketFactory base) { this.d = base; }
        @Override public String[] getDefaultCipherSuites() { return d.getDefaultCipherSuites(); }
        @Override public String[] getSupportedCipherSuites() { return d.getSupportedCipherSuites(); }
        @Override public Socket createSocket(Socket s, String h, int p, boolean a) throws IOException { return patch(d.createSocket(s, h, p, a)); }
        @Override public Socket createSocket(String h, int p) throws IOException { return patch(d.createSocket(h, p)); }
        @Override public Socket createSocket(String h, int p, InetAddress lh, int lp) throws IOException { return patch(d.createSocket(h, p, lh, lp)); }
        @Override public Socket createSocket(InetAddress h, int p) throws IOException { return patch(d.createSocket(h, p)); }
        @Override public Socket createSocket(InetAddress a, int p, InetAddress la, int lp) throws IOException { return patch(d.createSocket(a, p, la, lp)); }
        private Socket patch(Socket s) {
            if (s instanceof SSLSocket) ((SSLSocket) s).setEnabledProtocols(new String[]{"TLSv1.2"});
            return s;
        }
    }
}

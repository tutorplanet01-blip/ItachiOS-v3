package com.shinobi.os3;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.os.Environment;
import android.os.Handler;
import android.os.StatFs;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQ_VOICE = 777;
    private TextView tvSystemStatus, tvBigClock, tvBigDate, tvAiPrompt, tvItachiReply;
    private View nightOverlay;
    private boolean isNightOn = false;
    private WindowManager wm;
    private View floatingOrb;
    private boolean isOrbShowing = false;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private CountDownTimer activeTimer;
    private List<ResolveInfo> allApps = new ArrayList<ResolveInfo>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            setContentView(R.layout.activity_main);

            tvSystemStatus = (TextView) findViewById(R.id.tvSystemStatus);
            tvBigClock = (TextView) findViewById(R.id.tvBigClock);
            tvBigDate = (TextView) findViewById(R.id.tvBigDate);
            tvAiPrompt = (TextView) findViewById(R.id.tvAiPrompt);
            tvItachiReply = (TextView) findViewById(R.id.tvItachiReply);
            nightOverlay = findViewById(R.id.nightOverlay);

            initItachiVoice();
            startLiveClock();
            indexAllApps();
            setupOgAppRow();
            updateDeviceStats();

            View.OnClickListener aiTrigger = new View.OnClickListener() {
                @Override public void onClick(View v) { triggerVoiceOrCommand(); }
            };
            findViewById(R.id.topAiBar).setOnClickListener(aiTrigger);
            findViewById(R.id.btnEyeAi).setOnClickListener(aiTrigger);

            findViewById(R.id.btnDockWifi).setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { toggleWifiWithGate(); }
            });

            findViewById(R.id.btnDockBt).setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { toggleBluetoothWithGate(); }
            });

            findViewById(R.id.btnDockDrawer).setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { openAllAppsDrawer(); }
            });

            findViewById(R.id.btnDockFloat).setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { toggleFloatingOrb(); }
            });

            findViewById(R.id.btnDockDimmer).setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    isNightOn = !isNightOn;
                    nightOverlay.setVisibility(isNightOn ? View.VISIBLE : View.GONE);
                    itachiSpeak(isNightOn ? "Tsukuyomi night veil activated." : "The shadows have lifted.");
                }
            });
        } catch (Throwable t) {
            TextView errView = new TextView(this);
            errView.setBackgroundColor(Color.BLACK);
            errView.setTextColor(Color.RED);
            errView.setPadding(24, 24, 24, 24);
            errView.setText("SHARINGAN DEBUG LOG:\n" + t.toString());
            setContentView(errView);
        }
    }

    private void initItachiVoice() {
        try {
            tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
                @Override public void onInit(int status) {
                    if (status == TextToSpeech.SUCCESS) {
                        tts.setLanguage(Locale.UK);
                        tts.setPitch(0.76f);
                        tts.setSpeechRate(0.88f);
                        ttsReady = true;
                        itachiSpeak("Sharingan online. All KitKat hardware sensors linked.");
                    }
                }
            });
        } catch (Exception ignored) {}
    }

    private void itachiSpeak(String line) {
        if (tvItachiReply != null) {
            tvItachiReply.setText("“" + line + "”");
        }
        if (ttsReady && tts != null) {
            try {
                tts.speak(line, TextToSpeech.QUEUE_FLUSH, null);
            } catch (Exception ignored) {}
        }
    }

    private void triggerVoiceOrCommand() {
        try {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Itachi Uchiha...");
            startActivityForResult(intent, REQ_VOICE);
        } catch (Exception e) {
            openItachiCommandDialog();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VOICE && resultCode == RESULT_OK && data != null) {
            ArrayList<String> res = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (res != null && !res.isEmpty()) {
                processItachiCommand(res.get(0));
            }
        }
    }

    private void openItachiCommandDialog() {
        final EditText input = new EditText(this);
        input.setHint("battery, timer 10, note <text>, read notes, clean, storage...");
        new AlertDialog.Builder(this)
                .setTitle("∞ ITACHI AI TERMINAL")
                .setView(input)
                .setPositiveButton("EXECUTE", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        processItachiCommand(input.getText().toString());
                    }
                })
                .setNegativeButton("CANCEL", null)
                .show();
    }

    private void processItachiCommand(String raw) {
        String cmd = raw.toLowerCase().trim();
        if (cmd.isEmpty()) return;
        tvAiPrompt.setText("> " + raw);

        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        if (cmd.contains("volume up") || cmd.contains("louder")) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
            itachiSpeak("I have raised the volume.");
        } else if (cmd.contains("volume down") || cmd.contains("quieter")) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
            itachiSpeak("Lowering the sound, as you wish.");
        } else if (cmd.contains("volume max") || cmd.contains("full volume")) {
            int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            am.setStreamVolume(AudioManager.STREAM_MUSIC, max, AudioManager.FLAG_SHOW_UI);
            itachiSpeak("Volume set to maximum power.");
        } else if (cmd.contains("mute") || cmd.contains("silent")) {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI);
            itachiSpeak("Silence falls over the battlefield.");
        } else if (cmd.contains("brightness up") || cmd.contains("brighter")) {
            setSystemBrightness(220);
            itachiSpeak("I have illuminated the shadows. Brightness increased.");
        } else if (cmd.contains("brightness down") || cmd.contains("dim")) {
            setSystemBrightness(45);
            itachiSpeak("Dimming the screen to conserve your chakra.");
        } else if (cmd.contains("brightness max") || cmd.contains("full brightness")) {
            setSystemBrightness(255);
            itachiSpeak("Screen brightness raised to maximum.");
        } else if (cmd.contains("battery") || cmd.contains("chakra")) {
            checkBatteryStatus();
        } else if (cmd.startsWith("timer")) {
            startShinobiTimer(cmd);
        } else if (cmd.startsWith("note ")) {
            saveShinobiNote(raw.substring(5).trim());
        } else if (cmd.contains("read note") || cmd.contains("notes")) {
            readShinobiNotes();
        } else if (cmd.contains("clear note")) {
            getSharedPreferences("ItachiScrolls", MODE_PRIVATE).edit().remove("notes").apply();
            itachiSpeak("All scroll notes have been burned to ash.");
        } else if (cmd.contains("clean") || cmd.contains("boost")) {
            boostRam();
        } else if (cmd.contains("storage") || cmd.contains("system")) {
            checkStorageStats();
        } else if (cmd.contains("wifi")) {
            toggleWifiWithGate();
        } else if (cmd.contains("blue")) {
            toggleBluetoothWithGate();
        } else if (cmd.startsWith("open ")) {
            String target = cmd.replaceFirst("open ", "").trim();
            PackageManager pm = getPackageManager();
            for (ResolveInfo info : allApps) {
                String label = info.loadLabel(pm).toString();
                if (label.toLowerCase().contains(target)) {
                    itachiSpeak("Opening " + label + ", as you wish.");
                    Intent launch = pm.getLaunchIntentForPackage(info.activityInfo.packageName);
                    if (launch != null) startActivity(launch);
                    return;
                }
            }
            itachiSpeak("I searched the scrolls, but could not find " + target + ".");
        } else if (cmd.contains("app") || cmd.contains("drawer")) {
            itachiSpeak("Opening your shinobi scrolls.");
            openAllAppsDrawer();
        } else if (cmd.contains("set")) {
            itachiSpeak("Opening the Itachi system hub.");
            openItachiSettings();
        } else if (cmd.contains("who are you") || cmd.contains("itachi")) {
            itachiSpeak("I am Itachi Uchiha of the Leaf. Even in darkness, I protect this system.");
        } else if (cmd.contains("time")) {
            String now = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
            itachiSpeak("The current time is " + now + ".");
        } else if (cmd.contains("ram") || cmd.contains("status")) {
            updateDeviceStats();
            itachiSpeak(tvSystemStatus.getText().toString());
        } else if (trySolveMath(cmd)) {
            // handled
        } else {
            itachiSpeak("I heard you: " + raw + ". Try battery, timer, note, clean, or storage.");
        }
}
private void checkBatteryStatus() {
IntentFilter ifilter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
Intent b = registerReceiver(null, ifilter);
if (b != null) {
int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
int pct = (int) ((level / (float) scale) * 100);
int tempTenths = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
float tempC = tempTenths / 10f;
int status = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
itachiSpeak("Chakra reserves at " + pct + " percent" + (charging ? " and charging" : "") + ". Core temperature is " + tempC + " degrees Celsius.");
}
}
private void startShinobiTimer(String cmd) {
try {
String digits = cmd.replaceAll("[^0-9]", "");
int mins = digits.isEmpty() ? 5 : Integer.parseInt(digits);
if (activeTimer != null) activeTimer.cancel();
itachiSpeak("Timer set for " + mins + " minutes. Focus your mind.");
activeTimer = new CountDownTimer(mins * 60000L, 1000L) {
@Override public void onTick(long ms) {
long sec = ms / 1000;
tvSystemStatus.setText("TIMER: " + (sec / 60) + "m " + (sec % 60) + "s REMAINING");
}
@Override public void onFinish() {
updateDeviceStats();
try {
ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_ALARM, 90);
tg.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 800);
} catch (Exception ignored) {}
itachiSpeak("Time has expired, shinobi.");
}
}.start();
} catch (Exception e) {
itachiSpeak("Specify minutes, such as timer 10.");
}
}
private void saveShinobiNote(String text) {
if (text.isEmpty()) return;
SharedPreferences prefs = getSharedPreferences("ItachiScrolls", MODE_PRIVATE);
String existing = prefs.getString("notes", "");
String updated = existing.isEmpty() ? ("• " + text) : (existing + "\n• " + text);
prefs.edit().putString("notes", updated).apply();
itachiSpeak("Inscribed into your private scroll: " + text);
}
private void readShinobiNotes() {
String notes = getSharedPreferences("ItachiScrolls", MODE_PRIVATE).getString("notes", "");
if (notes.isEmpty()) {
itachiSpeak("Your scroll is currently empty.");
return;
}
itachiSpeak("Reading your inscribed scroll.");
new AlertDialog.Builder(this)
.setTitle("UCHIHA PRIVATE SCROLL")
.setMessage(notes)
.setPositiveButton("CLOSE", null)
.show();
}
private void boostRam() {
ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
ActivityManager.MemoryInfo before = new ActivityManager.MemoryInfo();
am.getMemoryInfo(before);
PackageManager pm = getPackageManager();
for (ApplicationInfo app : pm.getInstalledApplications(0)) {
if (!app.packageName.equals(getPackageName())) {
try { am.killBackgroundProcesses(app.packageName); } catch (Exception ignored) {}
}
}
ActivityManager.MemoryInfo after = new ActivityManager.MemoryInfo();
am.getMemoryInfo(after);
long freeMb = after.availMem / (1024 * 1024);
long gained = Math.max(0, (after.availMem - before.availMem) / (1024 * 1024));
updateDeviceStats();
itachiSpeak("Background shadows cleared. " + gained + " megabytes recovered. Free RAM is now " + freeMb + " megabytes.");
}
private void checkStorageStats() {
StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
long availBytes = (long) stat.getAvailableBlocks() * (long) stat.getBlockSize();
float freeGb = availBytes / (1024f * 1024f * 1024f);
String formatted = String.format(Locale.US, "%.2f", freeGb);
itachiSpeak("Internal storage has " + formatted + " gigabytes free on Android " + Build.VERSION.RELEASE + ".");
}
private boolean trySolveMath(String cmd) {
try {
String normalized = cmd.toLowerCase(Locale.US)
.replace("multiplied by", "*")
.replace("divided by", "/")
.replace("plus", "+")
.replace("minus", "-")
.replace("times", "*")
.replace("multiply", "*")
.replace("divide", "/")
.replace(" x ", " * ");
String cleaned = normalized.replaceAll("[^0-9+*/.\\-]", " ").replaceAll("\\s+", " ").trim();
String[] parts = cleaned.split("\\s+");
if (parts.length == 3) {
double a = Double.parseDouble(parts[0]);
double b = Double.parseDouble(parts[2]);
double ans = 0;
if (parts[1].equals("+")) ans = a + b;
else if (parts[1].equals("-")) ans = a - b;
else if (parts[1].equals("*") || parts[1].equals("x")) ans = a * b;
else if (parts[1].equals("/") && b != 0) ans = a / b;
else return false;
String out = (ans == (long) ans) ? String.valueOf((long) ans) : String.valueOf(ans);
itachiSpeak("The answer is " + out + ".");
return true;
}
} catch (Exception ignored) {}
return false;
}
private void setSystemBrightness(int val) {
try {
Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, val);
WindowManager.LayoutParams lp = getWindow().getAttributes();
lp.screenBrightness = val / 255f;
getWindow().setAttributes(lp);
} catch (Exception ignored) {}
}
private void startLiveClock() {
final Handler h = new Handler();
h.post(new Runnable() {
@Override public void run() {
tvBigClock.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date()));
tvBigDate.setText(new SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(new Date()).toUpperCase());
h.postDelayed(this, 10000);
}
});
}
private void indexAllApps() {
PackageManager pm = getPackageManager();
Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
allApps = pm.queryIntentActivities(mainIntent, 0);
Collections.sort(allApps, new Comparator<ResolveInfo>() {
@Override public int compare(ResolveInfo a, ResolveInfo b) {
return a.loadLabel(getPackageManager()).toString()
.compareToIgnoreCase(b.loadLabel(getPackageManager()).toString());
}
});
}
private void setupOgAppRow() {
bindOgSlot(R.id.slotApp1, R.id.imgApp1, R.id.txtApp1, new String[]{"file", "browser", "explorer"}, "Files", false);
bindOgSlot(R.id.slotApp2, R.id.imgApp2, R.id.txtApp2, new String[]{"gallery", "photos"}, "Gallery", false);
bindOgSlot(R.id.slotApp3, R.id.imgApp3, R.id.txtApp3, new String[]{"video", "movie", "player"}, "Videos", false);
bindOgSlot(R.id.slotApp4, R.id.imgApp4, R.id.txtApp4, new String[]{"camera"}, "Camera", false);
bindOgSlot(R.id.slotApp5, R.id.imgApp5, R.id.txtApp5, new String[]{"settings"}, "Itachi Hub", true);
}
private void bindOgSlot(int slotId, int imgId, int txtId, String[] keywords, String fallbackLabel, final boolean isItachiSettings) {
PackageManager pm = getPackageManager();
ImageView iv = (ImageView) findViewById(imgId);
TextView tv = (TextView) findViewById(txtId);
View slot = findViewById(slotId);
ResolveInfo matched = null;
for (ResolveInfo info : allApps) {
String label = info.loadLabel(pm).toString().toLowerCase();
String pkg = info.activityInfo.packageName.toLowerCase();
for (String kw : keywords) {
if (label.contains(kw) || pkg.contains(kw)) {
matched = info;
break;
}
}
if (matched != null) break;
}
if (matched != null) {
iv.setImageDrawable(matched.loadIcon(pm));
tv.setText(isItachiSettings ? "Itachi Hub" : matched.loadLabel(pm).toString());
final String targetPkg = matched.activityInfo.packageName;
slot.setOnClickListener(new View.OnClickListener() {
@Override public void onClick(View v) {
if (isItachiSettings) openItachiSettings();
else {
Intent launch = getPackageManager().getLaunchIntentForPackage(targetPkg);
if (launch != null) startActivity(launch);
}
}
});
} else {
iv.setImageResource(android.R.drawable.sym_def_app_icon);
tv.setText(fallbackLabel);
slot.setOnClickListener(new View.OnClickListener() {
@Override public void onClick(View v) {
if (isItachiSettings) openItachiSettings();
else openAllAppsDrawer();
}
});
}
}
private void openAllAppsDrawer() {
final PackageManager pm = getPackageManager();
final String[] names = new String[allApps.size()];
for (int i = 0; i < allApps.size(); i++) {
names[i] = allApps.get(i).loadLabel(pm).toString();
}
new AlertDialog.Builder(this)
.setTitle("UCHIHA SCROLLS (" + names.length + " APPS)")
.setItems(names, new DialogInterface.OnClickListener() {
@Override public void onClick(DialogInterface d, int which) {
String pkg = allApps.get(which).activityInfo.packageName;
Intent launch = pm.getLaunchIntentForPackage(pkg);
if (launch != null) startActivity(launch);
}
})
.setNegativeButton("CLOSE", null)
.show();
}
private void updateDeviceStats() {
ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
am.getMemoryInfo(mi);
long freeMb = mi.availMem / (1024 * 1024);
tvSystemStatus.setText("FREE RAM: " + freeMb + " MB | " + allApps.size() + " OG APPS");
}
private void toggleWifiWithGate() {
final WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
final boolean target = !wifi.isWifiEnabled();
itachiSpeak("Confirm Wi-Fi transition.");
new AlertDialog.Builder(this)
.setTitle("SHARINGAN GATE")
.setMessage("Allow Itachi AI to turn Wi-Fi " + (target ? "ON" : "OFF") + "?")
.setPositiveButton("ALLOW", new DialogInterface.OnClickListener() {
@Override public void onClick(DialogInterface d, int w) {
wifi.setWifiEnabled(target);
itachiSpeak(target ? "Wi-Fi connection established." : "Wi-Fi severed.");
}
})
.setNegativeButton("DENY", null).show();
}
private void toggleBluetoothWithGate() {
final BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
if (bt == null) return;
final boolean target = !bt.isEnabled();
itachiSpeak("Confirm Bluetooth transition.");
new AlertDialog.Builder(this)
.setTitle("SHARINGAN GATE")
.setMessage("Allow Itachi AI to turn Bluetooth " + (target ? "ON" : "OFF") + "?")
.setPositiveButton("ALLOW", new DialogInterface.OnClickListener() {
@Override public void onClick(DialogInterface d, int w) {
if (target) bt.enable(); else bt.disable();
itachiSpeak(target ? "Bluetooth sensors active." : "Bluetooth deactivated.");
}
})
.setNegativeButton("DENY", null).show();
}
private void toggleFloatingOrb() {
if (isOrbShowing && floatingOrb != null) {
wm.removeView(floatingOrb);
isOrbShowing = false;
itachiSpeak("Sharingan orb recalled.");
return;
}
wm = (WindowManager) getSystemService(WINDOW_SERVICE);
TextView orb = new TextView(this);
orb.setText("∞");
orb.setTextSize(22);
orb.setTextColor(Color.parseColor("#FF3B1F"));
orb.setBackgroundColor(Color.parseColor("#DD090A0F"));
orb.setPadding(24, 14, 24, 14);
int type = (Build.VERSION.SDK_INT >= 26)
? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
: WindowManager.LayoutParams.TYPE_PHONE;
final WindowManager.LayoutParams params = new WindowManager.LayoutParams(
WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
params.gravity = Gravity.TOP | Gravity.LEFT;
params.x = 60; params.y = 140;
orb.setOnTouchListener(new View.OnTouchListener() {
int ix, iy; float tx, ty;
@Override public boolean onTouch(View v, MotionEvent e) {
if (e.getAction() == MotionEvent.ACTION_DOWN) { ix = params.x; iy = params.y; tx = e.getRawX(); ty = e.getRawY(); return true; }
if (e.getAction() == MotionEvent.ACTION_MOVE) { params.x = ix + (int)(e.getRawX() - tx); params.y = iy + (int)(e.getRawY() - ty); wm.updateViewLayout(floatingOrb, params); return true; }
if (e.getAction() == MotionEvent.ACTION_UP && Math.abs(e.getRawX() - tx) < 10) { triggerVoiceOrCommand(); return true; }
return false;
}
});
floatingOrb = orb;
wm.addView(floatingOrb, params);
isOrbShowing = true;
itachiSpeak("Floating Sharingan deployed.");
}
private void openItachiSettings() {
LinearLayout box = new LinearLayout(this);
box.setOrientation(LinearLayout.VERTICAL);
box.setPadding(36, 24, 36, 24);
TextView info = new TextView(this);
info.setText("Brightness Control:");
box.addView(info);
SeekBar sb = new SeekBar(this);
sb.setMax(255); sb.setProgress(150);
sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
@Override public void onProgressChanged(SeekBar s, int p, boolean f) {
if (f) setSystemBrightness(Math.max(15, p));
}
@Override public void onStartTrackingTouch(SeekBar s) {}
@Override public void onStopTrackingTouch(SeekBar s) {}
});
box.addView(sb);
new AlertDialog.Builder(this)
.setTitle("ITACHI SYSTEM HUB")
.setView(box)
.setPositiveButton("ANDROID SETTINGS", new DialogInterface.OnClickListener() {
@Override public void onClick(DialogInterface d, int w) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
})
.setNegativeButton("CLOSE", null)
.show();
}
@Override
protected void onDestroy() {
if (tts != null) { tts.stop(); tts.shutdown(); }
if (activeTimer != null) { activeTimer.cancel(); }
super.onDestroy();
}
@Override public void onBackPressed() { }
}







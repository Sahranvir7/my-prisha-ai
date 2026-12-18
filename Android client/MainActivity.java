package ai.prisha.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.telecom.TelecomManager;
import android.telephony.PhoneStateListener;
import android.telephony.TelephonyManager;
import java.util.Locale;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONObject;
import android.database.Cursor;
import android.provider.ContactsContract;
import android.net.Uri;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.telecom.TelecomManager;
import android.telephony.PhoneStateListener;
import android.telephony.TelephonyManager;
import java.util.Locale;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONObject;
import android.database.Cursor;
import android.provider.ContactsContract;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import android.speech.tts.TextToSpeech;

/**
 * PRISHA AI — Android app.
 *
 * The whole web app (index.html + assets) is bundled inside the APK and served
 * from 127.0.0.1, so every screen works offline. The AI endpoints (/api/chat,
 * /api/owner) need your deployed Vercel URL; set it once from the first screen
 * (or later from the small gear in the top-right corner).
 */
public class MainActivity extends Activity {

    private static final String PREFS = "prisha_prefs";
    private static final String KEY_API_BASE = "api_base";
    private static final String KEY_ONBOARDED = "onboarded";
    private static final int MIC_REQUEST_CODE = 101;
    private static final int CONTACTS_REQUEST_CODE = 102;
    private static final int CALL_REQUEST_CODE = 103;
    private static final int PHONE_STATE_REQUEST_CODE = 104;
    private static final String BUILD_STAMP = "My Prisha · APK 3.1 · auto greeting · 18-12-2026";

    /** The live PRISHA website this build opens. Empty string = bundled app only. */
    private static final String BAKED_SERVER = "https://prisha-ai-vercel-v8.vercel.app";

    private static final int BG = Color.parseColor("#07030f");
    private static final int INK = Color.parseColor("#f6f1ff");
    private static final int MUTED = Color.parseColor("#9b8fb8");
    private static final int VIOLET = Color.parseColor("#a855f7");
    private static final int NEON = Color.parseColor("#c026ff");

    private FrameLayout root;
    private WebView webView;
    private ProgressBar progress;
    private LocalServer server;
    private PermissionRequest pendingPermission;
    private String localUrl;
    private String pendingContactName;
    private String pendingCallNumber;
    private TextToSpeech speaker;
    private boolean speakerReady;
    private PhoneStateListener callWatcher;
    private String ringingNumber;
    private boolean greeted;
    private boolean fellBack;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        setContentView(root);

        if (!prefs().getBoolean(KEY_ONBOARDED, false) && BAKED_SERVER.length() > 0) {
            // This build ships with the live website already connected.
            prefs().edit().putString(KEY_API_BASE, BAKED_SERVER).putBoolean(KEY_ONBOARDED, true).apply();
        }

        server = new LocalServer(getAssets());
        server.setApiBase(prefs().getString(KEY_API_BASE, ""));

        initSpeaker();
        askPhoneStatePermission();
        startCallWatcher();

        if (prefs().getBoolean(KEY_ONBOARDED, false)) {
            openApp();
        } else {
            showSetup(false, null);
        }
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private int dp(float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    // ---------------------------------------------------------------- setup

    private void showSetup(final boolean firstRun, String message) {
        destroyWebView();
        root.removeAllViews();

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER);
        column.setPadding(dp(26), dp(26), dp(26), dp(26));
        column.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView logo = new TextView(this);
        logo.setText("P");
        logo.setTextColor(Color.WHITE);
        logo.setTextSize(30);
        logo.setGravity(Gravity.CENTER);
        logo.setTypeface(logo.getTypeface(), android.graphics.Typeface.BOLD);
        GradientDrawable badge = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{VIOLET, NEON});
        badge.setCornerRadius(dp(18));
        logo.setBackground(badge);
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams(dp(64), dp(64));
        logoParams.bottomMargin = dp(14);
        logo.setLayoutParams(logoParams);
        column.addView(logo);

        TextView title = new TextView(this);
        title.setText("My Prisha");
        title.setTextColor(INK);
        title.setTextSize(28);
        title.setGravity(Gravity.CENTER);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        column.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText(firstRun ? "App APK ke andar hi hai — bas AI server ka pata chahiye" : "AI server address");
        subtitle.setTextColor(MUTED);
        subtitle.setTextSize(13.5f);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, dp(6), 0, dp(20));
        column.addView(subtitle);

        final EditText input = new EditText(this);
        input.setHint("https://prisha-ai.vercel.app");
        input.setHintTextColor(Color.parseColor("#7c7192"));
        input.setTextColor(INK);
        input.setTextSize(15);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        String saved = prefs().getString(KEY_API_BASE, "");
        if (saved != null && saved.length() > 0) input.setText(saved);
        GradientDrawable field = new GradientDrawable();
        field.setColor(Color.parseColor("#0d0620"));
        field.setCornerRadius(dp(14));
        field.setStroke(dp(1), Color.parseColor("#3a2a55"));
        input.setBackground(field);
        input.setPadding(dp(14), dp(14), dp(14), dp(14));
        column.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (message != null) {
            TextView error = new TextView(this);
            error.setText(message);
            error.setTextColor(Color.parseColor("#fecaca"));
            error.setTextSize(12);
            error.setPadding(dp(4), dp(10), dp(4), 0);
            column.addView(error);
        }

        Button connect = new Button(this);
        connect.setText("Save & open app");
        connect.setAllCaps(false);
        connect.setTextColor(Color.WHITE);
        connect.setTextSize(16);
        GradientDrawable buttonBg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.parseColor("#7c3aed"), NEON});
        buttonBg.setCornerRadius(dp(14));
        connect.setBackground(buttonBg);
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        buttonParams.topMargin = dp(16);
        connect.setLayoutParams(buttonParams);
        connect.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String url = input.getText().toString().trim();
                if (url.length() > 0 && !url.startsWith("http://") && !url.startsWith("https://")) {
                    url = "https://" + url;
                }
                if (url.startsWith("http://") && !url.contains("localhost") && !url.contains("127.0.0.1")) {
                    showSetup(false, "HTTPS URL daalo (http:// sirf local testing ke liye).");
                    return;
                }
                prefs().edit().putString(KEY_API_BASE, url).putBoolean(KEY_ONBOARDED, true).apply();
                server.setApiBase(url);
                openApp();
            }
        });
        column.addView(connect);

        Button offline = new Button(this);
        offline.setText("AI ke bina kholo (offline)");
        offline.setAllCaps(false);
        offline.setTextColor(MUTED);
        offline.setTextSize(13.5f);
        offline.setBackgroundColor(Color.TRANSPARENT);
        LinearLayout.LayoutParams offlineParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        offlineParams.topMargin = dp(4);
        offline.setLayoutParams(offlineParams);
        offline.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs().edit().putString(KEY_API_BASE, "").putBoolean(KEY_ONBOARDED, true).apply();
                server.setApiBase("");
                openApp();
            }
        });
        column.addView(offline);

        TextView hint = new TextView(this);
        hint.setText("Saare 8 screens, orb aur settings APK ke andar bundled hain — internet ke bina bhi khulte hain. "
                + "AI chat, voice aur owner login ke liye apna Vercel deployment ka HTTPS URL chahiye.");
        hint.setTextColor(MUTED);
        hint.setTextSize(11);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(2), dp(14), dp(2), 0);
        column.addView(hint);

        TextView stamp = new TextView(this);
        stamp.setText(BUILD_STAMP);
        stamp.setTextColor(Color.parseColor("#6d6485"));
        stamp.setTextSize(10);
        stamp.setGravity(Gravity.CENTER);
        stamp.setPadding(0, dp(16), 0, 0);
        column.addView(stamp);

        root.addView(column);
    }


    /** JS bridge: web app se "YouTube kholo" jaise commands native side par aate hain. */
    public class NativeBridge {
        @JavascriptInterface
        public void open(final String intentUrl, final String label) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    confirmIntent(intentUrl, label);
                }
            });
        }

        @JavascriptInterface
        public void call(final String who) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    startCall(who);
                }
            });
        }

        @JavascriptInterface
        public void toast(final String message) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Toast.makeText(MainActivity.this, message, Toast.LENGTH_SHORT).show();
                }
            });
        }
    }

    /** Har app-open par pehle permission: "kholna hai? Haan / Nahi". */
    private void confirmIntent(String intentUrl, String label) {
        Intent intent;
        try {
            intent = Intent.parseUri(intentUrl, Intent.URI_INTENT_SCHEME);
        } catch (Exception error) {
            Toast.makeText(this, "Ye link khol nahi payi: " + error.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        String name = (label != null && label.length() > 0) ? label : appLabelFor(intent.getPackage());
        confirmLaunch(intent, name);
    }

    private void confirmLaunch(final Intent intent, String name) {
        new AlertDialog.Builder(this)
                .setTitle("Permission")
                .setMessage(name + " kholna hai?")
                .setPositiveButton("Haan, kholo", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        launch(intent);
                    }
                })
                .setNegativeButton("Nahi", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Toast.makeText(MainActivity.this, "Theek hai, cancel kar diya.", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private String appLabelFor(String pkg) {
        if (pkg == null) return "App";
        try {
            PackageManager manager = getPackageManager();
            return String.valueOf(manager.getApplicationLabel(manager.getApplicationInfo(pkg, 0)));
        } catch (Exception notFound) {
            return pkg;
        }
    }

    private void launch(Intent intent) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (ActivityNotFoundException missing) {
            String fallback = intent.getStringExtra("browser_fallback_url");
            if (fallback != null) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(fallback)));
                    return;
                } catch (Exception ignored) {
                }
            }
            Toast.makeText(this, "Ye app phone me install nahi hai.", Toast.LENGTH_LONG).show();
        } catch (Exception error) {
            Toast.makeText(this, "Khol nahi payi: " + error.getMessage(), Toast.LENGTH_LONG).show();
        }
    }


    // ------------------------------------------------------- phone call

    /** "Rahul ko phone lagao" -> contact dhoondh kar, permission lekar call. */
    private void startCall(String who) {
        String raw = who == null ? "" : who.trim();
        String digits = raw.replaceAll("[^0-9+]", "");
        if (digits.length() >= 7) {
            confirmCall(digits, raw);
            return;
        }
        if (raw.length() == 0) {
            Toast.makeText(this, "Kisko phone lagana hai? Naam batao.", Toast.LENGTH_SHORT).show();
            return;
        }
        pendingContactName = raw;
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, CONTACTS_REQUEST_CODE);
            return;
        }
        lookupAndConfirm(raw);
    }

    private void lookupAndConfirm(String name) {
        String number = findNumber(name);
        if (number == null) {
            Toast.makeText(this, name + " contacts me nahi mila.", Toast.LENGTH_LONG).show();
            return;
        }
        confirmCall(number, name);
    }

    private String findNumber(String name) {
        Cursor cursor = null;
        try {
            Uri uri = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(name));
            String[] columns = {ContactsContract.CommonDataKinds.Phone.NUMBER};
            cursor = getContentResolver().query(uri, columns, null, null, null);
            if (cursor != null && cursor.moveToFirst()) return cursor.getString(0);
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) {
                try {
                    cursor.close();
                } catch (Exception ignored) {
                }
            }
        }
        return null;
    }

    private void confirmCall(final String number, String label) {
        new AlertDialog.Builder(this)
                .setTitle("Permission")
                .setMessage(label + " ko phone lagau? (" + number + ")")
                .setPositiveButton("Haan, call karo", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        placeCall(number);
                    }
                })
                .setNegativeButton("Nahi", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Toast.makeText(MainActivity.this, "Theek hai, call cancel.", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void placeCall(String number) {
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            pendingCallNumber = number;
            requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, CALL_REQUEST_CODE);
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(number)));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception failed) {
            try {
                startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))));
            } catch (Exception ignored) {
                Toast.makeText(this, "Call app nahi khul payi.", Toast.LENGTH_LONG).show();
            }
        }
    }



    // ------------------------------------------------------- update check

    private int installedVersionCode() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        } catch (Exception error) {
            return 0;
        }
    }

    /** Server par rakhi app-update.json se naya version check karta hai. */
    private void checkForUpdate(final boolean manual) {
        final String base = prefs().getString(KEY_API_BASE, "");
        if (base == null || base.length() == 0) {
            if (manual) Toast.makeText(this, "Pehle server URL set karo (gear se).", Toast.LENGTH_LONG).show();
            return;
        }
        if (manual) Toast.makeText(this, "Update check ho raha hai…", Toast.LENGTH_SHORT).show();

        new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection connection = null;
                try {
                    String root = base;
                    while (root.endsWith("/")) root = root.substring(0, root.length() - 1);
                    URL url = new URL(root + "/app-update.json");
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setConnectTimeout(12000);
                    connection.setReadTimeout(12000);
                    connection.setRequestProperty("Accept", "application/json");
                    if (connection.getResponseCode() != 200) throw new Exception("HTTP " + connection.getResponseCode());

                    BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()));
                    StringBuilder text = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) text.append(line);
                    reader.close();

                    JSONObject json = new JSONObject(text.toString());
                    final int remoteCode = json.optInt("versionCode", 0);
                    final String remoteName = json.optString("versionName", "");
                    final String apkUrl = json.optString("apkUrl", "");
                    final String notes = json.optString("notes", "");
                    final int current = installedVersionCode();

                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (remoteCode > current && apkUrl.length() > 0) {
                                showUpdateDialog(remoteName, notes, apkUrl, current);
                            } else if (manual) {
                                Toast.makeText(MainActivity.this,
                                        "App latest hai (v" + current + ")", Toast.LENGTH_SHORT).show();
                            }
                        }
                    });
                } catch (final Exception failed) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (manual) {
                                Toast.makeText(MainActivity.this,
                                        "Update check nahi chala: " + failed.getMessage(), Toast.LENGTH_LONG).show();
                            }
                        }
                    });
                } finally {
                    if (connection != null) connection.disconnect();
                }
            }
        }).start();
    }

    private void showUpdateDialog(String versionName, String notes, final String apkUrl, int current) {
        String message = "Tumhare paas v" + current + " hai." + (versionName.length() > 0 ? " Naya: v" + versionName + "." : "")
                + (notes.length() > 0 ? "\n\n" + notes : "");
        new AlertDialog.Builder(this)
                .setTitle("Naya update available")
                .setMessage(message)
                .setPositiveButton("Download", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl)));
                        } catch (Exception error) {
                            Toast.makeText(MainActivity.this, "Download link nahi khula.", Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton("Baad me", null)
                .show();
    }


    /** App khulte hi Prisha khud baat karti hai (native TTS, gesture ki zaroorat nahi). */
    private void greetOnOpen() {
        if (greeted) return;
        greeted = true;
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                if (ringingNumber != null) return;
                String[] lines = {
                        "Namaste! Main Prisha hoon. Bolo, kya karna hai?",
                        "Hi! Main Prisha hoon. Kya help chahiye?",
                        "Aa gaye! Bolo, kya karna hai?"
                };
                sayOutLoud(lines[(int) (Math.random() * lines.length)]);
            }
        }, 2500);
    }

    // ------------------------------------------------- incoming call sahayak

    private void initSpeaker() {
        speaker = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int status) {
                if (status != TextToSpeech.SUCCESS || speaker == null) return;
                int hindi = speaker.setLanguage(new Locale("hi", "IN"));
                if (hindi == TextToSpeech.LANG_MISSING_DATA || hindi == TextToSpeech.LANG_NOT_SUPPORTED) {
                    speaker.setLanguage(Locale.ENGLISH);
                }
                speakerReady = true;
            }
        });
    }

    private void sayOutLoud(String text) {
        if (speakerReady && speaker != null) {
            speaker.speak(text, TextToSpeech.QUEUE_FLUSH, null, "prisha-call");
        }
    }

    private void askPhoneStatePermission() {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS},
                    PHONE_STATE_REQUEST_CODE);
        }
    }

    private void startCallWatcher() {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return;
        if (callWatcher != null) return;
        try {
            TelephonyManager telephony = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
            if (telephony == null) return;
            callWatcher = new PhoneStateListener() {
                @Override
                public void onCallStateChanged(int state, String number) {
                    if (state == TelephonyManager.CALL_STATE_RINGING) {
                        onIncomingCall(number);
                    } else if (state == TelephonyManager.CALL_STATE_IDLE) {
                        ringingNumber = null;
                    }
                }
            };
            telephony.listen(callWatcher, PhoneStateListener.LISTEN_CALL_STATE);
        } catch (Exception ignored) {
        }
    }

    /** Call aane par: naam bolo, phir poochho — uthana hai ya chhod dena. */
    private void onIncomingCall(String number) {
        ringingNumber = number;
        String name = (number == null || number.length() == 0) ? null : nameForNumber(number);
        final String who = name != null ? name : (number != null && number.length() > 0 ? number : "kisi ka number chhupa hua hai");
        sayOutLoud("Call aa rahi hai, " + who + " ki. Uthana hai ya chhod dena?");
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Call aa rahi hai")
                        .setMessage(who)
                        .setPositiveButton("Uthao", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                answerCall();
                            }
                        })
                        .setNegativeButton("Chhod do", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                declineCall();
                            }
                        })
                        .setNeutralButton("Chup karao", null)
                        .show();
            }
        });
    }

    private String nameForNumber(String number) {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null;
        Cursor cursor = null;
        try {
            Uri uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number));
            cursor = getContentResolver().query(uri, new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) return cursor.getString(0);
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) {
                try {
                    cursor.close();
                } catch (Exception ignored) {
                }
            }
        }
        return null;
    }

    private void answerCall() {
        if (checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Call uthane ki permission nahi mili — phone app se uthao.", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            TelecomManager telecom = (TelecomManager) getSystemService(Context.TELECOM_SERVICE);
            if (telecom == null) throw new IllegalStateException("telecom service nahi mila");
            telecom.acceptRingingCall();
        } catch (Exception blocked) {
            Toast.makeText(this,
                    "Android 10+ par call uthana sirf default Phone app kar sakta hai. Phone app se uthao.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void declineCall() {
        try {
            TelecomManager telecom = (TelecomManager) getSystemService(Context.TELECOM_SERVICE);
            if (telecom == null) throw new IllegalStateException("telecom service nahi mila");
            if (checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) {
                throw new SecurityException("permission");
            }
            telecom.endCall();
        } catch (Exception blocked) {
            Toast.makeText(this, "Call kaatna bhi default Phone app hi kar sakta hai. Notification se cut kar do.",
                    Toast.LENGTH_LONG).show();
        }
    }

    // ------------------------------------------------------------------ app

    private void openApp() {
        destroyWebView();
        root.removeAllViews();

        int port;
        try {
            if (server == null) server = new LocalServer(getAssets());
            server.setApiBase(prefs().getString(KEY_API_BASE, ""));
            port = server.start();
        } catch (Exception error) {
            showSetup(false, "App files load nahi ho paye: " + error.getMessage());
            return;
        }

        webView = new WebView(this);
        webView.setBackgroundColor(BG);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportZoom(false);
        settings.setUserAgentString(settings.getUserAgentString() + " MyPrisha/2.1");

        webView.addJavascriptInterface(new NativeBridge(), "PrishaNative");

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        handlePagePermission(request);
                    }
                });
            }

            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (progress != null) {
                    progress.setProgress(newProgress);
                    progress.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
                }
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (url.startsWith("intent:")) {
                    confirmIntent(url, null);
                    return true;
                }
                if (url.startsWith("http://127.0.0.1")) return false;
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    confirmLaunch(new Intent(Intent.ACTION_VIEW, Uri.parse(url)), "Browser");
                    return true;
                }
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (progress != null) progress.setVisibility(View.GONE);
            }

            @Override
            public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
                try {
                    root.removeView(view);
                    view.destroy();
                } catch (Exception ignored) {
                }
                Toast.makeText(MainActivity.this, "App dobara load ho rahi hai…", Toast.LENGTH_SHORT).show();
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        openApp();
                    }
                }, 700);
                return true;
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame() && !fellBack && localUrl != null) {
                    fellBack = true;
                    Toast.makeText(MainActivity.this,
                            "Website nahi khuli — offline app chal rahi hai", Toast.LENGTH_LONG).show();
                    view.loadUrl(localUrl);
                }
            }
        });

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        FrameLayout.LayoutParams progressParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3));
        progressParams.gravity = Gravity.TOP;

        root.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(progress, progressParams);
        root.addView(settingsButton());

        localUrl = "http://127.0.0.1:" + port + "/index.html";
        fellBack = false;
        // APK ke andar wali app chalti hai (v18, tez voice). AI calls /api/* se
        // apne deployed server par jaati hain (proxy ke through).
        try {
            webView.loadUrl(localUrl);
        } catch (Exception failed) {
            showSetup(false, "App load nahi ho payi: " + failed.getMessage());
            return;
        }
        checkForUpdate(false);
        greetOnOpen();
    }

    /** Small translucent gear so the server address can be changed later. */
    private View settingsButton() {
        TextView gear = new TextView(this);
        gear.setText("⚙");
        gear.setTextSize(16);
        gear.setTextColor(Color.parseColor("#d8b4fe"));
        gear.setGravity(Gravity.CENTER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Color.parseColor("#B3110A20"));
        circle.setStroke(dp(1), Color.parseColor("#55a855f7"));
        gear.setBackground(circle);
        gear.setAlpha(0.75f);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(34), dp(34));
        params.gravity = Gravity.TOP | Gravity.END;
        params.topMargin = dp(6);
        params.rightMargin = dp(6);
        gear.setLayoutParams(params);
        gear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openServerDialog();
            }
        });
        return gear;
    }

    private void openServerDialog() {
        final EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        field.setSingleLine(true);
        field.setHint("https://prisha-ai.vercel.app");
        String current = prefs().getString(KEY_API_BASE, "");
        if (current != null && current.length() > 0) field.setText(current);

        new AlertDialog.Builder(this)
                .setTitle("AI server URL")
                .setMessage("Vercel deployment ka HTTPS address. Khali chhodne par app offline mode me chalega.")
                .setView(field)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String url = field.getText().toString().trim();
                        if (url.length() > 0 && !url.startsWith("http://") && !url.startsWith("https://")) {
                            url = "https://" + url;
                        }
                        prefs().edit().putString(KEY_API_BASE, url).apply();
                        server.setApiBase(url);
                        Toast.makeText(MainActivity.this,
                                url.length() == 0 ? "Offline mode" : "Server saved", Toast.LENGTH_SHORT).show();
                        openApp();
                    }
                })
                .setNeutralButton("Update check", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        checkForUpdate(true);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ------------------------------------------------------------ permissions

    private void handlePagePermission(PermissionRequest request) {
        boolean wantsAudio = false;
        for (String resource : request.getResources()) {
            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource)) wantsAudio = true;
        }
        if (!wantsAudio) {
            request.deny();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            request.grant(request.getResources());
            return;
        }
        pendingPermission = request;
        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC_REQUEST_CODE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        boolean grantedNow = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;

        if (requestCode == PHONE_STATE_REQUEST_CODE) {
            if (grantedNow) startCallWatcher();
            else Toast.makeText(this, "Call aane par naam batane ke liye Phone permission chahiye.", Toast.LENGTH_LONG).show();
            return;
        }
        if (requestCode == CONTACTS_REQUEST_CODE) {
            if (grantedNow && pendingContactName != null) lookupAndConfirm(pendingContactName);
            else Toast.makeText(this, "Contacts ki permission ke bina naam se call nahi kar sakti. Number bolo.", Toast.LENGTH_LONG).show();
            return;
        }
        if (requestCode == CALL_REQUEST_CODE) {
            if (grantedNow && pendingCallNumber != null) {
                String number = pendingCallNumber;
                pendingCallNumber = null;
                placeCall(number);
            } else {
                Toast.makeText(this, "Call permission nahi mili — dialer khol deti hoon.", Toast.LENGTH_LONG).show();
                if (pendingCallNumber != null) {
                    try {
                        startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(pendingCallNumber))));
                    } catch (Exception ignored) {
                    }
                }
            }
            return;
        }
        if (requestCode != MIC_REQUEST_CODE) return;
        boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
        if (pendingPermission != null) {
            if (granted) {
                pendingPermission.grant(pendingPermission.getResources());
            } else {
                pendingPermission.deny();
                Toast.makeText(this, "Mic permission ke bina voice assistant nahi chalega.", Toast.LENGTH_LONG).show();
            }
            pendingPermission = null;
        }
    }

    // ---------------------------------------------------------------- lifecycle

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
            return;
        }
        super.onBackPressed();
    }

    private void destroyWebView() {
        if (webView != null) {
            root.removeView(webView);
            webView.stopLoading();
            webView.loadUrl("about:blank");
            webView.destroy();
            webView = null;
        }
        if (progress != null) {
            root.removeView(progress);
            progress = null;
        }
        if (server != null) server.stop();
        server = null;
    }

    @Override
    protected void onDestroy() {
        if (speaker != null) {
            try {
                speaker.stop();
                speaker.shutdown();
            } catch (Exception ignored) {
            }
            speaker = null;
        }
        destroyWebView();
        super.onDestroy();
    }
}

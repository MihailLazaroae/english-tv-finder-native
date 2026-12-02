package ro.englishtv.finder;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import java.util.*;

/** Native player with in-app CC toggle, including while WebView video is fullscreen. */
public class MainActivity extends Activity {
    private static final int CAPTURE=41, RECORD=42;
    private final String[][] stations={
        {"France 24 English","https://www.france24.com/en/live"},
        {"Al Jazeera English","https://www.aljazeera.com/video/live/"},
        {"DW English","https://www.dw.com/en/live-tv/s-100825"},
        {"Sky News","https://news.sky.com/watch-live"},
        {"Euronews English","https://www.euronews.com/live"},
        {"CBS News","https://www.cbsnews.com/live/"},
        {"ABC News Live","https://abcnews.go.com/Live"},
        {"NBC News NOW","https://www.nbcnews.com/now"},
        {"TRT World","https://www.trtworld.com/live"},
        {"NHK World-Japan","https://www3.nhk.or.jp/nhkworld/en/live/"},
        {"Bloomberg","https://www.bloomberg.com/live"},
        {"NASA+","https://plus.nasa.gov/"},
        {"UN Web TV","https://webtv.un.org/en"},
        {"PBS NewsHour","https://www.pbs.org/newshour/"},
        {"ARTE English","https://www.arte.tv/en/"}
    };
    private final Set<String> allowed=new HashSet<>();
    private FrameLayout stage;private WebView web;private View full;private WebChromeClient.CustomViewCallback fullCallback;
    private TextView caption,status;
    private Button cc;
    private boolean active,pending;
    private android.content.SharedPreferences preferences;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable expireCaption = () -> caption.setVisibility(View.GONE);
    private int stationIndex;
    private long session;
    private final BroadcastReceiver receiver=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){
        if (i.getLongExtra("session", 0) != session) return;
        String kind=i.getStringExtra("kind"),text=i.getStringExtra("text");if(kind==null)return;
        switch(kind){case "caption":if(active){caption.setText(text);caption.setVisibility(View.VISIBLE);ui.removeCallbacks(expireCaption);ui.postDelayed(expireCaption, 4500);}break;
            case "status":if(active)status.setText(text);break;
            case "error":status.setText(text);setActive(false);break;
            case "stopped":setActive(false);break;}
    }};
    @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);for(String[] s:stations)allowed.add(Uri.parse(s[1]).getHost());
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Color.rgb(13,21,33));
        LinearLayout toolbar=new LinearLayout(this);toolbar.setOrientation(LinearLayout.HORIZONTAL);
        preferences = getSharedPreferences("viewer", MODE_PRIVATE);
        Button choose = new Button(this);
        choose.setText("Posturi TV");
        choose.setOnClickListener(v -> showStations());
        toolbar.addView(choose, new LinearLayout.LayoutParams(0, -2, 1));
        Button settings = new Button(this);
        settings.setText("Stil CC");
        settings.setOnClickListener(v -> showCaptionSettings());
        toolbar.addView(settings);
        cc = new Button(this);
        cc.setText("CC · EN OFF");
        toolbar.addView(cc);
        root.addView(toolbar,new LinearLayout.LayoutParams(-1,-2));
        status=new TextView(this);status.setPadding(12,6,12,6);status.setText("Alege postul. CC EN generează text din sunetul capturabil.");root.addView(status,new LinearLayout.LayoutParams(-1,-2));
        stage=new FrameLayout(this);root.addView(stage,new LinearLayout.LayoutParams(-1,0,1));web=new WebView(this);stage.addView(web,new FrameLayout.LayoutParams(-1,-1));caption=new TextView(this);caption.setTextSize(23);caption.setTextColor(Color.WHITE);caption.setBackgroundColor(0xe8000000);caption.setGravity(Gravity.CENTER);caption.setPadding(12,8,12,8);caption.setMaxLines(3);FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);cp.bottomMargin=16;stage.addView(caption,cp);caption.setVisibility(View.GONE);setContentView(root);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        root.requestApplyInsets();
        WebSettings ws=web.getSettings();ws.setJavaScriptEnabled(true);ws.setDomStorageEnabled(true);ws.setAllowFileAccess(false);ws.setAllowContentAccess(false);ws.setJavaScriptCanOpenWindowsAutomatically(false);ws.setSupportMultipleWindows(false);ws.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);ws.setSafeBrowsingEnabled(true);
        web.setWebViewClient(new WebViewClient(){@Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){if(!r.isForMainFrame())return false;return !allowed(r.getUrl());}
            @Override public void onReceivedError(WebView w,WebResourceRequest r,WebResourceError e){if(r.isForMainFrame())status.setText("Sursa TV nu s-a încărcat. Unele televiziuni nu acceptă playerul nativ.");}
            @Override public void onReceivedSslError(WebView w,SslErrorHandler h,android.net.http.SslError e){h.cancel();status.setText("Conexiune nesigură blocată.");}
            @Override public void onSafeBrowsingHit(WebView w,WebResourceRequest r,int t,SafeBrowsingResponse response){response.backToSafety(true);status.setText("Site blocat de Safe Browsing.");}});
        web.setWebChromeClient(new WebChromeClient(){@Override public void onPermissionRequest(PermissionRequest r){r.deny();}
            @Override public void onShowCustomView(View view,CustomViewCallback cb){if(full!=null){cb.onCustomViewHidden();return;}full=view;fullCallback=cb;setFullscreen(true);web.setVisibility(View.GONE);stage.addView(view,0,new FrameLayout.LayoutParams(-1,-1));caption.bringToFront();}
            @Override public void onHideCustomView(){hideFull();}});
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, new IntentFilter(CaptionService.ACTION), Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(receiver, new IntentFilter(CaptionService.ACTION), CaptionService.PERMISSION, null);
        }
        applyCaptionStyle();
        selectStation(Math.max(0, Math.min(stations.length - 1, preferences.getInt("station", 0))));
        cc.setOnClickListener(v->{if(active||pending){stopCC();return;}if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},RECORD);return;}requestCapture();});
    }
    private void selectStation(int index) {
        stopCC();
        hideFull();
        stationIndex = index;
        preferences.edit().putInt("station", index).apply();
        status.setText(stations[index][0]);
        web.loadUrl(stations[index][1]);
    }

    private void showStations() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setHint("Caută posturi");
        CheckBox favoritesOnly = new CheckBox(this);
        favoritesOnly.setText("Doar favorite");
        CheckBox favorite = new CheckBox(this);
        favorite.setText("Salvează postul curent la favorite");
        String key = "favorite:" + stations[stationIndex][0];
        favorite.setChecked(preferences.getBoolean(key, false));
        ListView list = new ListView(this);
        panel.addView(search);
        panel.addView(favoritesOnly);
        panel.addView(favorite);
        panel.addView(list, new LinearLayout.LayoutParams(-1, dp(240)));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Posturi TV")
                .setView(panel).setNegativeButton("Închide", null).create();
        ArrayList<Integer> indices = new ArrayList<>();
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
        list.setAdapter(adapter);
        Runnable refresh = () -> {
            String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
            indices.clear();
            adapter.clear();
            for (int i = 0; i < stations.length; i++) {
                String name = stations[i][0];
                if (name.toLowerCase(Locale.ROOT).contains(query)
                        && (!favoritesOnly.isChecked() || preferences.getBoolean("favorite:" + name, false))) {
                    indices.add(i);
                    adapter.add(name);
                }
            }
        };
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            public void onTextChanged(CharSequence value, int start, int before, int count) { refresh.run(); }
            public void afterTextChanged(android.text.Editable value) {}
        });
        favoritesOnly.setOnCheckedChangeListener((button, checked) -> refresh.run());
        favorite.setOnCheckedChangeListener((button, checked) -> {
            preferences.edit().putBoolean(key, checked).apply();
            refresh.run();
        });
        list.setOnItemClickListener((parent, view, position, id) -> {
            selectStation(indices.get(position));
            dialog.dismiss();
        });
        refresh.run();
        dialog.show();
    }

    private void showCaptionSettings() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        addStyleControl(panel, "Dimensiune", "size", new String[]{"Mică", "Medie", "Mare"}, 1);
        addStyleControl(panel, "Poziție", "position", new String[]{"Jos", "Centru", "Sus"}, 0);
        addStyleControl(panel, "Contrast", "contrast", new String[]{"Opac", "Semitransparent", "Galben pe negru"}, 0);
        new AlertDialog.Builder(this).setTitle("Stil CC").setView(panel)
                .setPositiveButton("Gata", null).show();
    }

    private void addStyleControl(LinearLayout panel, String label, String key, String[] options, int defaultValue) {
        TextView title = new TextView(this);
        title.setText(label);
        panel.addView(title);
        Spinner control = new Spinner(this);
        control.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, options));
        control.setSelection(preferences.getInt(key, defaultValue));
        control.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onNothingSelected(AdapterView<?> parent) {}
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                preferences.edit().putInt(key, position).apply();
                applyCaptionStyle();
            }
        });
        panel.addView(control);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void applyCaptionStyle() {
        int position = preferences.getInt("position", 0);
        int contrast = preferences.getInt("contrast", 0);
        FrameLayout.LayoutParams layout = (FrameLayout.LayoutParams) caption.getLayoutParams();
        layout.gravity = new int[]{Gravity.BOTTOM, Gravity.CENTER_VERTICAL, Gravity.TOP}[position];
        layout.topMargin = dp(12);
        layout.bottomMargin = dp(12);
        caption.setLayoutParams(layout);
        caption.setTextSize(new int[]{18, 24, 32}[preferences.getInt("size", 1)]);
        caption.setTextColor(contrast == 2 ? Color.YELLOW : Color.WHITE);
        caption.setBackgroundColor(contrast == 1 ? 0xb3000000 : Color.BLACK);
    }

    private boolean allowed(Uri u){return "https".equalsIgnoreCase(u.getScheme())&&u.getUserInfo()==null&&allowed.contains(u.getHost());}
    private void setFullscreen(boolean fullscreen) {
        if (Build.VERSION.SDK_INT >= 30 && getWindow().getInsetsController() != null) {
            WindowInsetsController controller = getWindow().getInsetsController();
            controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            if (fullscreen) controller.hide(WindowInsets.Type.systemBars());
            else controller.show(WindowInsets.Type.systemBars());
        } else {
            getWindow().getDecorView().setSystemUiVisibility(fullscreen
                    ? View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY : 0);
        }
    }

    private void hideFull(){if(full==null)return;setFullscreen(false);stage.removeView(full);full=null;web.setVisibility(View.VISIBLE);if(fullCallback!=null){fullCallback.onCustomViewHidden();fullCallback=null;}}
    private void requestCapture(){if(pending)return;pending=true;status.setText("Confirmă partajarea audio prin Android. Nu sunt capturate cadre video.");MediaProjectionManager m=getSystemService(MediaProjectionManager.class);startActivityForResult(m.createScreenCaptureIntent(),CAPTURE);}
    @Override public void onRequestPermissionsResult(int req,String[] permissions,int[] grants){super.onRequestPermissionsResult(req,permissions,grants);if(req==RECORD){if(grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED)requestCapture();else status.setText("Permisiunea audio este necesară pentru CC.");}}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==CAPTURE){boolean wanted=pending;pending=false;if(wanted&&result==RESULT_OK&&data!=null){session=SystemClock.elapsedRealtimeNanos();setActive(true);status.setText("Pornesc transcrierea…");Intent i=new Intent(this,CaptionService.class).putExtra(CaptionService.EXTRA_TOKEN,data).putExtra("session",session);try{startForegroundService(i);}catch(Exception e){setActive(false);status.setText("Android nu a permis pornirea capturii.");}}else status.setText("Subtitrare neactivată.");}}
    private void setActive(boolean on){active=on;cc.setText(on?"CC · EN ON":"CC · EN OFF");if(!on){ui.removeCallbacks(expireCaption);caption.setText("");caption.setVisibility(View.GONE);}}
    private void stopCC(){pending=false;session=0;if(active)stopService(new Intent(this,CaptionService.class));setActive(false);}
    @Override public void onBackPressed(){if(full!=null){hideFull();return;}if(web.canGoBack()){web.goBack();return;}super.onBackPressed();}
    @Override protected void onStop(){super.onStop();if(!pending)stopCC();}
    @Override protected void onDestroy(){stopCC();unregisterReceiver(receiver);web.destroy();super.onDestroy();}
}

package online.soovee.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.os.SystemClock;
import java.util.Map;
import java.util.HashMap;
import java.util.LinkedHashMap;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.media3.common.util.UnstableApi;
import org.json.JSONArray;
import org.json.JSONObject;
import java.net.Inet4Address;
import java.net.URI;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** A separate Enigma2-first app. Native aerial TV is an explicitly selected alternative. */
@UnstableApi public final class EnigmaActivity extends Activity {
    private static final int BG=0xff10192b,PANEL=0x22ffffff,CARD=0x20ffffff,LINE=0x38ffffff,INK=0xffeff7ff,MUTED=0xffa4bacd,ACCENT=0xff65d7de,OK=0xff7ee8b7,WARN=0xffffc88a;
    private static final String[] PAGES={"Živé TV","Program","Přijímač","Ovladač","Nahrávky","Připojení"};
    private static final int MATCH=ViewGroup.LayoutParams.MATCH_PARENT, WRAP=ViewGroup.LayoutParams.WRAP_CONTENT;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    /** The whole guide takes the projector ten seconds to read; nothing on the screen may wait for it. */
    private final ExecutorService guideIo=Executors.newSingleThreadExecutor(EnigmaActivity::quiet);
    private final ExecutorService logoIo=Executors.newFixedThreadPool(2,EnigmaActivity::quiet);
    /** The guide and the logos may take their time; the picture may not. */
    private static Thread quiet(Runnable work){return new Thread(()->{android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);work.run();},"quiet");}
    private final ExecutorService playIo=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private LinearLayout shell,content,nav,header;
    private TextView badge, state;
    private Typeface font;
    private SharedPreferences saved;
    private ReceiverClient client;
    private ReceiverClient.Snapshot snapshot;
    private final List<ReceiverClient.Service> groups=new ArrayList<>(),channels=new ArrayList<>();
    private ReceiverClient.Service selectedGroup,selected;
    private final List<ReceiverClient.Programme> programmes=new ArrayList<>();
    private List<JSONObject> recordings=java.util.Collections.emptyList();
    private boolean recordingsLoaded, compact, liveScreen, remoteArmed, closed;
    private NetworkStage stage;
    private NetworkStageView stageView,overlayView;
    private final Map<String,ReceiverClient.Service> stageServices=new LinkedHashMap<>();
    private GuideMemory guides=new GuideMemory();
    /** When each channel's whole guide was read; the bouquet's covers only the next hours. */
    private final Map<String,Long> guideRead=new HashMap<>();
    private long guidesRead;
    private List<Channel> stageChannels=new ArrayList<>();
    private boolean stageHeld, stageOkDown, compatiblePreferred,localDialog,remoteKeyHeld;
    private volatile boolean directMode; private volatile int remoteEpoch;
    private int consumeUp=-1;
    private static final long HOLD_OK_MS=500;
    private final Runnable stageHoldFeedback=this::showStageHoldFeedback;
    private void showStageHoldFeedback(){
        if(stageOkDown&&stage!=null&&stage.hbbHoldAvailable()&&live!=null&&!playbackPending){
            stageHeld=true;stage.hbbHoldCue(true);redrawStage();
        }
    }
    private void cancelStageHold(){ui.removeCallbacks(stageHoldFeedback);stageOkDown=false;stageHeld=false;if(stage!=null){stage.hbbHoldCue(false);redrawStage();}}

    private final Runnable hideOverlay=()->{if(stage!=null){stage.hideInfo();redrawStage();}};
    private final Runnable updateClock=new Runnable(){@Override public void run(){if(!closed){redrawStage();refreshGuide();ui.postDelayed(this,15000);}}};
    private boolean autoConnecting;
    private int page, generation, epgTicket, screenTicket, renderedPage=-1;
    private volatile int groupTicket;
    private volatile int playbackTicket;
    private boolean playbackPending, allGroups=true, defaultCatalogue=true;
    private String mediaSignal="";
    private AlertDialog playerErrorDialog;
    private static final long PAGE_AFTER=1500, HUSH=300, TYPING=1500, GUIDE_EVERY=20*60_000, GUIDE_WHOLE=3*60*60_000;
    /** The station's own page over the picture, the same browser as in Soovee TV; kept for the next channel. */
    private HbbtvView web;
    private String pageAddress;
    private boolean silence, webOk, webHeld;
    /** The key held down in the page: its release belongs there too, even when the page has just closed. */
    private int inPage=-1;
    private final Runnable openPage=this::openPage, hush=this::hush, numbered=this::numbered;
    /** Watching goes on where it stopped: after starting the app and after coming back from Home. */
    private boolean resume=true;
    private NetworkLogos networkLogos;
    private String notification="", channelError="", epgError="";
    private Bitmap screen;
    private ImageView osd;
    private TextView remoteNote;
    private LivePlayer live;
    private View curtain;
    /** The station whose picture has really come; null while nothing plays. */
    private String shown;
    private FrameLayout playback;
    private int dp(float n){return Math.round(getResources().getDisplayMetrics().density*n);}
    private final Runnable poll=new Runnable(){@Override public void run(){if(liveScreen&&page==3&&!closed){fetchScreen(false);ui.postDelayed(this,1800);}}};

    @Override public void onCreate(Bundle b){super.onCreate(b);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);font=getResources().getFont(R.font.manrope);saved=getSharedPreferences("enigma_private",MODE_PRIVATE);root=new FrameLayout(this);root.setBackgroundResource(R.drawable.backdrop);setContentView(root);networkLogos=new NetworkLogos(this);stage=new NetworkStage(new Words("Kanály","Program","Rádia","Oblíbené kanály","Všechny kanály","Potom: %s","Program není k dispozici","běží %d minut","Zvuk a titulky","Načítám kanály…","všechny","oblíbené"),ZoneId.systemDefault());page=5;render();ui.postDelayed(updateClock,15000);attemptAutoConnect();}
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);if(live==null)render();}
    @Override protected void onStart(){super.onStart();if(client!=null&&resume)playLast();}
    @Override protected void onStop(){super.onStop();if(autoConnecting){generation++;autoConnecting=false;notification="Automatické připojení zrušeno.";}exitDirect(false);stopScreen();remoteArmed=false;resume=resume&&client==null||live!=null||playbackPending;stopPlayback(resume);closeWeb();}
    @Override protected void onDestroy(){closed=true;generation++;ui.removeCallbacksAndMessages(null);stopPlayback(false);io.shutdownNow();logoIo.shutdownNow();guideIo.shutdownNow();playIo.shutdownNow();closeWeb();super.onDestroy();}
    @Override public void onBackPressed(){if(directMode){exitDirect(true);return;}if(live!=null||playback!=null){stopPlayback(true);return;}if(page!=0&&client!=null){if(compact)show(0);else manage();return;}super.onBackPressed();}
    private void show(int p){if(autoConnecting&&p!=5){generation++;autoConnecting=false;notification="Automatické připojení zrušeno.";}if(page==3&&p!=3){exitDirect(false);stopScreen();remoteArmed=false;}page=p;if(p==0||p==1)stage.browse(p==1);render();}
    private void render(){if(closed)return;compact=getResources().getConfiguration().screenWidthDp<760;
        if(directMode&&page==3){renderDirect();return;}
        if(client!=null&&!compact&&(page==0||page==1)){renderStage();return;}
        // The receiver's own pages have no place for the small picture.
        if(stage!=null&&stage.behind()!=null)stopPlayback(false);
        stageView=null;View old=root.findFocus();Object focus=renderedPage==page && old!=null ? old.getTag() : null;renderedPage=page;root.removeAllViews();
        shell=vert();shell.setPadding(dp(compact?12:22),dp(10),dp(compact?12:22),dp(12));root.addView(shell,new FrameLayout.LayoutParams(MATCH,MATCH));
        header=horiz();header.setGravity(Gravity.CENTER_VERTICAL);shell.addView(header,new LinearLayout.LayoutParams(MATCH,dp(compact?64:72)));
        LinearLayout brand=vert();TextView name=label("soovee TV",compact?24:28,INK,true);brand.addView(name);brand.addView(label(client==null?"SÍŤOVÝ PŘIJÍMAČ":"ZPĚT  ·  NASTAVENÍ",11,ACCENT,true));header.addView(brand,new LinearLayout.LayoutParams(0,WRAP,1));
        String device=snapshot==null?"Nepřipojeno":snapshot.device().optString("model","Enigma2");badge=label(client==null?"●  "+device:"●  "+device,compact?12:15,client==null?MUTED:OK,true);header.addView(badge);
        LinearLayout row=vert();shell.addView(row,new LinearLayout.LayoutParams(MATCH,0,1));nav=horiz();nav.setPadding(dp(2),dp(2),dp(2),dp(2));
        HorizontalScrollView hs=new HorizontalScrollView(this);hs.setHorizontalScrollBarEnabled(false);hs.addView(nav,new HorizontalScrollView.LayoutParams(WRAP,WRAP));row.addView(hs,new LinearLayout.LayoutParams(MATCH,WRAP));
        // On a television everything is reached from the settings; a phone keeps its row of buttons.
        if(compact)for(int i=0;i<PAGES.length;i++){final int ix=i;Button b=button(i==0?"Kanály":PAGES[i],()->show(ix));if(i==page)b.setTextColor(0xff5cc8ff);b.setTag("nav-"+i);addNav(b);}
        if(compact)addNav(button("Anténa",this::aerial));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);content=vert();content.setPadding(0,dp(9),dp(2),dp(8));scroll.addView(content,new ScrollView.LayoutParams(MATCH,WRAP));row.addView(scroll,new LinearLayout.LayoutParams(MATCH,0,1));
        if(!notification.isEmpty()){state=label(notification,14,WARN,false);state.setPadding(dp(12),dp(8),dp(12),dp(8));state.setBackground(box(CARD,12,LINE,1));content.addView(state);gap(content,8);}else state=null;
        switch(page){case 0->tvPage();case 1->guidePage();case 2->receiverPage();case 3->remotePage();case 4->recordingsPage();default->connectionPage();}
        if(focus!=null){View next=root.findViewWithTag(focus);if(next!=null)next.post(next::requestFocus);}
    }
    private void addNav(Button b){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(compact?100:111),dp(42));p.setMargins(0,dp(2),dp(6),dp(2));nav.addView(b,p);}
    private LinearLayout vert(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout horiz(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    private TextView label(String t,int size,int c,boolean bold){TextView v=new TextView(this);v.setText(t);v.setTextColor(c);v.setTextSize(size);v.setFontFeatureSettings("kern");v.setTypeface(font,bold?Typeface.BOLD:Typeface.NORMAL);v.setFontVariationSettings(bold?"'wght' 650":"'wght' 450");v.setLineSpacing(dp(2),1.02f);return v;}
    private GradientDrawable box(int color,int radius,int border,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(stroke>0)d.setStroke(dp(stroke),border);return d;}
    private StateListDrawable controls(){StateListDrawable s=new StateListDrawable();s.addState(new int[]{android.R.attr.state_pressed},box(0x55ffffff,18,0xffffffff,2));s.addState(new int[]{android.R.attr.state_focused},box(0x4fffffff,18,0xffffffff,2));s.addState(new int[]{},box(CARD,18,LINE,1));return s;}
    private Button button(String t,Runnable run){Button b=new Button(this);b.setText(t);b.setTextSize(15);b.setTextColor(INK);b.setTypeface(font,Typeface.BOLD);b.setFontVariationSettings("'wght' 600");b.setAllCaps(false);b.setGravity(Gravity.CENTER);b.setPadding(dp(12),dp(6),dp(12),dp(6));b.setMinHeight(dp(48));b.setBackground(controls());b.setFocusable(true);b.setTag("button:"+t);b.setOnClickListener(v->run.run());return b;}
    private void head(String t,String sub){content.addView(label(t,compact?25:32,INK,true));content.addView(label(sub,14,MUTED,false));gap(content,8);}
    private LinearLayout card(LinearLayout place){LinearLayout c=vert();c.setPadding(dp(16),dp(13),dp(16),dp(13));c.setBackground(box(PANEL,18,LINE,1));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(MATCH,WRAP);p.bottomMargin=dp(10);place.addView(c,p);return c;}
    private void gap(LinearLayout into,int size){into.addView(new View(this),new LinearLayout.LayoutParams(1,dp(size)));}
    private void addButton(LinearLayout p,String text,Runnable run){Button b=button(text,run);LinearLayout.LayoutParams x=new LinearLayout.LayoutParams(MATCH,dp(50));x.topMargin=dp(8);p.addView(b,x);}
    private void pair(LinearLayout p,String a,Runnable ra,String b,Runnable rb){LinearLayout r=horiz();Button b1=button(a,ra),b2=button(b,rb);LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(0,dp(52),1);l.rightMargin=dp(6);r.addView(b1,l);r.addView(b2,new LinearLayout.LayoutParams(0,dp(52),1));gap(p,8);p.addView(r);}
    private void field(LinearLayout card,String name,String value){card.addView(label(name.toUpperCase(Locale.ROOT),11,MUTED,true));card.addView(label(value==null||value.isEmpty()?"—":value,16,INK,false));gap(card,8);}
    private boolean requireReceiver(){if(client!=null)return true;head("Připojte přijímač","Nejdřív zadejte síťovou adresu OpenWebif.");addButton(content,"Nastavit připojení",()->show(5));return false;}
    private void announce(String n){notification=n;if(!closed&&(playback==null||stage.behind()!=null)){if(stageView!=null||overlayView!=null)renderStage();else if(state!=null)state.setText(n);else render();}}
    private String reason(Throwable e){return e.getMessage()==null?"Přijímač není dostupný.":e.getMessage();}
    private interface Request<T>{T run()throws Exception;}
    private <T> void task(Request<T> request,Consumer<T> success,Consumer<Throwable> fail){task(io,request,success,fail);}
    private <T> void task(ExecutorService io,Request<T> request,Consumer<T> success,Consumer<Throwable> fail){int token=generation;io.execute(()->{try{T v=request.run();ui.post(()->{if(!closed&&generation==token)success.accept(v);});}catch(Exception e){ui.post(()->{if(!closed&&generation==token)fail.accept(e);});}});}
    private EditText input(String hint,String value,boolean secret){EditText e=new EditText(this);e.setSingleLine(true);e.setText(value);e.setHint(hint);e.setTextColor(INK);e.setHintTextColor(MUTED);e.setTextSize(16);e.setTypeface(font);e.setPadding(dp(12),dp(8),dp(12),dp(8));e.setBackground(controls());if(secret)e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);else e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);e.setTypeface(font);e.setFontVariationSettings("'wght' 500");return e;}
    private void connectionPage(){head("Připojení","Přijímač zůstává u antény. Obraz dekóduje toto zařízení.");LinearLayout c=card(content);c.addView(label("OpenWebif · domácí síť",20,INK,true));gap(c,10);EditText address=input("IP přijímače nebo http(s)://IP:port",saved.getString("address",""),false);c.addView(address,new LinearLayout.LayoutParams(MATCH,dp(54)));gap(c,10);EditText user=input("Uživatelské jméno (nepovinné)","",false);c.addView(user,new LinearLayout.LayoutParams(MATCH,dp(54)));gap(c,8);EditText password=input("Heslo OpenWebif (jen pro tuto relaci)","",true);c.addView(password,new LinearLayout.LayoutParams(MATCH,dp(54)));
        pair(c,"Připojit",()->{try{connect(ReceiverClient.Address.parse(address.getText().toString()),user.getText().toString(),password.getText().toString());password.setText("");}catch(IllegalArgumentException ex){announce(ex.getMessage());}},"Najít v síti",()->discover());
        if(autoConnecting)addButton(c,"Zrušit automatické připojení",()->{generation++;autoConnecting=false;notification="Automatické připojení zrušeno.";render();});
        if(saved.getBoolean("auto_receiver",false)){c.addView(label("Automaticky: pouze naposled potvrzený přijímač ve stejné síti, bez hesla a bez naladění. Kontroluje se typ přijímače a seznam skupin.",13,MUTED,false));addButton(c,"Vypnout automatické připojení",()->{forgetAutoReceiver();if(autoConnecting){generation++;autoConnecting=false;}notification="Automatické připojení vypnuto.";render();});}
        else c.addView(label("Po úspěšném ručním připojení bez přihlášení si aplikace zapamatuje síť a přijímač pro příští spuštění. Heslo se nikdy neukládá.",13,MUTED,false));
        c.addView(label("Vyhledávání zkouší jen OpenWebif na portu 80 v místním /24 segmentu. Neotevírá stream ani tuner. Při jiném portu nebo hesle zadejte adresu ručně. Přijímač nesmí být veřejně vystavený internetu.",13,MUTED,false));
        LinearLayout d=card(content);d.addView(label("Dekódování tohoto zařízení",18,INK,true));field(d,"HEVC / H.265",codec());field(d,"Přehrávání","Media3 · původní MPEG-TS · bez přepočtu");if(client!=null)addButton(d,"Odpojit",()->{forgetAutoReceiver();autoConnecting=false;stopPlayback(false);stopScreen();generation++;client=null;snapshot=null;screen=null;screenshotBusy=false;groups.clear();channels.clear();programmes.clear();selected=null;selectedGroup=null;recordings=java.util.Collections.emptyList();recordingsLoaded=false;notification="Odpojeno.";render();});
    }
    private String codec(){try{int n=0,hw=0;for(MediaCodecInfo c:new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos())if(!c.isEncoder())for(String t:c.getSupportedTypes())if("video/hevc".equalsIgnoreCase(t)){n++;boolean hardware=android.os.Build.VERSION.SDK_INT>=29?c.isHardwareAccelerated():!(c.getName().startsWith("OMX.google.")||c.getName().startsWith("c2.android."));if(hardware)hw++;}return n==0?"HEVC dekodér nenalezen":hw>0?"HEVC dostupné · "+hw+" hardwarových dekodérů (1080p50 ještě neověřeno)":"HEVC pouze softwarově · může být pomalé";}catch(Exception e){return "Nelze zjistit podporu dekodéru.";}}
    private void connect(ReceiverClient.Address address,String user,String password){connect(address,user,password,null);}
    private void connect(ReceiverClient.Address address,String user,String password,ReceiverReconnect.Saved expected){autoConnecting=expected!=null;stopScreen();stopPlayback(false);generation++;client=null;snapshot=null;screen=null;screenshotBusy=false;groups.clear();channels.clear();programmes.clear();selected=null;selectedGroup=null;recordings=java.util.Collections.emptyList();recordingsLoaded=false;remoteArmed=false;compatiblePreferred=false;stageServices.clear();forgetGuides();stageChannels.clear();stage.channels(stageChannels,null);notification=autoConnecting?"Připojuji známý přijímač automaticky…":"Připojuji přijímač…";render();ReceiverClient candidate=new ReceiverClient(address,user,password);
        task(()->{
            if(expected!=null){if(!expected.sameNetwork(networkKey(address)))throw new java.io.IOException("Síť se změnila.");JSONObject d=candidate.device();if(!expected.receiverMatches(d))throw new java.io.IOException("Přijímač neodpovídá uloženým údajům.");List<ReceiverClient.Service> g=candidate.bouquets();if(!expected.bouquetsMatch(g))throw new java.io.IOException("Skupiny stanic se změnily. Potvrďte přijímač ručně.");ReceiverClient.Snapshot snap=candidate.snapshot();if(!expected.receiverMatches(snap.device())||!expected.sameNetwork(networkKey(address)))throw new java.io.IOException("Přijímač nebo síť se změnila.");return new Object[]{snap,g};}
            ReceiverClient.Snapshot snap=candidate.snapshot();List<ReceiverClient.Service> g=candidate.bouquets();return new Object[]{snap,g};
        },v->{boolean automatic=expected!=null;autoConnecting=false;snapshot=(ReceiverClient.Snapshot)v[0];@SuppressWarnings("unchecked") List<ReceiverClient.Service> g=(List<ReceiverClient.Service>)v[1];groups.addAll(g);client=candidate;defaultCatalogue=true;allGroups=NetworkCatalogue.currentGroup(groups,false)==null;restoreCatalogueView();saved.edit().putString("address",address.base()).apply();if(!automatic){if((user==null||user.isBlank())&&(password==null||password.isEmpty()))rememberAutoReceiver(address,snapshot.device(),g);else forgetAutoReceiver();}notification=(automatic?"Automaticky připojeno · ":"Připojeno · ")+snapshot.device().optString("model")+" · "+groups.size()+" skupin";page=0;render();ReceiverClient.Service initial=initialGroup();if(initial!=null)loadGroup(initial);},e->{autoConnecting=false;page=5;notification=(expected!=null?"Automatické připojení se nezdařilo. Potvrďte ručně: ":"Připojení se nezdařilo: ")+reason(e);render();});
    }
    private ReceiverReconnect.Saved previousReceiver(){if(!saved.getBoolean("auto_receiver",false))return null;ReceiverReconnect.Saved r=new ReceiverReconnect.Saved(saved.getString("address",""),saved.getString("auto_network",""),saved.getString("auto_device",""),saved.getString("auto_bouquets",""));return r.valid()?r:null;}
    private void attemptAutoConnect(){ReceiverReconnect.Saved r=previousReceiver();if(r==null)return;try{ReceiverClient.Address address=ReceiverClient.Address.parse(r.address());if(!r.sameNetwork(networkKey(address))){notification="Známý přijímač není v této síti. Připojte se ručně.";render();return;}connect(address,"","",r);}catch(RuntimeException ignored){notification="Uložené připojení nelze ověřit. Připojte se ručně.";render();}}
    private void rememberAutoReceiver(ReceiverClient.Address address,JSONObject device,List<ReceiverClient.Service> groups){ReceiverReconnect.Saved r=new ReceiverReconnect.Saved(address.base(),networkKey(address),ReceiverReconnect.device(device),ReceiverReconnect.bouquets(groups));if(!r.valid()){forgetAutoReceiver();return;}saved.edit().putBoolean("auto_receiver",true).putString("auto_network",r.network()).putString("auto_device",r.receiver()).putString("auto_bouquets",r.bouquets()).apply();}
    private void forgetAutoReceiver(){saved.edit().remove("auto_receiver").remove("auto_network").remove("auto_device").remove("auto_bouquets").apply();}
    private String networkKey(ReceiverClient.Address address){try{ConnectivityManager manager=(ConnectivityManager)getSystemService(Context.CONNECTIVITY_SERVICE);Network n=manager.getActiveNetwork();android.net.NetworkCapabilities caps=manager.getNetworkCapabilities(n);LinkProperties props=manager.getLinkProperties(n);if(caps==null||props==null||caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN))return "";String transport=caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)?"wifi":caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)?"ethernet":"";for(android.net.RouteInfo route:props.getRoutes()){if(!route.isDefaultRoute()||!(route.getGateway() instanceof Inet4Address))continue;String gateway=route.getGateway().getHostAddress();for(LinkAddress l:props.getLinkAddresses()){if(!(l.getAddress() instanceof Inet4Address))continue;String key=ReceiverReconnect.network(transport,l.getAddress().getHostAddress(),l.getPrefixLength(),gateway,address.host());if(!key.isEmpty())return key;}}}catch(Exception ignored){}return "";}
    private void discover(){if(autoConnecting){generation++;autoConnecting=false;notification="Automatické připojení zrušeno.";render();}new AlertDialog.Builder(this).setTitle("Vyhledat přijímače v síti?").setMessage("Pouze lokální OpenWebif, maximálně 253 adres v aktuálním /24 segmentu na portu 80. Žádné přepínání ani změny zařízení.").setPositiveButton("Hledat",(d,w)->{String prefix=localPrefix();if(prefix==null){announce("Nelze zjistit místní IPv4 síť. Zadejte adresu ručně.");return;}announce("Hledám dostupné přijímače…");task(()->scan(prefix),hits->{notification=hits.isEmpty()?"Žádný OpenWebif nalezen. Zadejte adresu ručně.":"Nalezeno přijímačů: "+hits.size();render();if(!hits.isEmpty()){String[] names=hits.stream().map(a->a[0]+" · "+a[1]).toArray(String[]::new);new AlertDialog.Builder(this).setTitle("Vyberte přijímač").setItems(names,(di,ix)->connect(ReceiverClient.Address.parse(hits.get(ix)[0]),"","")).setNegativeButton("Zavřít",null).show();}},e->announce("Vyhledávání selhalo: "+reason(e)));}).setNegativeButton("Zrušit",null).show();}
    private String localPrefix(){try{ConnectivityManager manager=(ConnectivityManager)getSystemService(Context.CONNECTIVITY_SERVICE);Network n=manager.getActiveNetwork();LinkProperties p=manager.getLinkProperties(n);for(LinkAddress a:p.getLinkAddresses())if(a.getAddress() instanceof Inet4Address && a.getPrefixLength()<=24){String h=a.getAddress().getHostAddress();if(ReceiverClient.Address.privateIp(h))return h.substring(0,h.lastIndexOf('.')+1);}return null;}catch(Exception e){return null;}}
    private List<String[]> scan(String prefix)throws Exception{ExecutorService pool=Executors.newFixedThreadPool(16);try{List<Future<String[]>> jobs=new ArrayList<>();for(int i=1;i<255;i++){final String h=prefix+i;jobs.add(pool.submit(()->{try{JSONObject d=new ReceiverClient(ReceiverClient.Address.parse(h),"","",350).device();return new String[]{h,d.optString("model")};}catch(Exception e){return null;}}));}List<String[]> hits=new ArrayList<>();for(Future<String[]> f:jobs){try{String[] h=f.get(10,TimeUnit.SECONDS);if(h!=null)hits.add(h);}catch(Exception ignored){}}return hits;}finally{pool.shutdownNow();}}
    private ReceiverClient.Service initialGroup(){
        ReceiverClient.Service current=NetworkCatalogue.currentGroup(groups,false);if(current!=null)return current;
        return groups.stream().filter(s->s.name().toUpperCase(Locale.ROOT).contains("DVB-T2 (TV)")&&!radioGroup(s)).findFirst().orElse(groups.isEmpty()?null:groups.get(0));
    }
    private record GroupData(List<ReceiverClient.Service> primary,List<ReceiverClient.Service> all) { }
    private boolean radioGroup(ReceiverClient.Service s){String n=s.name().toUpperCase(Locale.ROOT);return n.contains("RADIO")||n.contains("RADIA")||n.contains("RÁDIO")||n.contains("RÁDIA");}
    private void loadGroup(ReceiverClient.Service group){int ticket=++groupTicket;epgTicket++;selectedGroup=group;selected=null;channels.clear();programmes.clear();channelError="";epgError="";notification="Načítám "+group.name()+"…";render();ReceiverClient c=client;List<ReceiverClient.Service> requestedGroups=allGroups?new ArrayList<>(groups):List.of(group);ReceiverClient.Service extra=NetworkCatalogue.currentTerrestrial(group)?NetworkCatalogue.currentGroup(groups,!radioGroup(group)):!allGroups?(radioGroup(group)?null:NetworkCatalogue.currentGroup(groups,true)):groups.stream().filter(x->!x.ref().equals(group.ref())&&(radioGroup(group)?!radioGroup(x)&&x.name().toUpperCase(Locale.ROOT).contains("DVB-T2"):radioGroup(x))).findFirst().orElse(null);
        task(()->{
            List<ReceiverClient.Service> primary=c.channels(group);Map<String,ReceiverClient.Service> unique=new LinkedHashMap<>();
            for(var service:primary)unique.putIfAbsent(service.ref(),service);
            List<ReceiverClient.Service> more=new ArrayList<>(requestedGroups);
            if(extra!=null&&!more.contains(extra))more.add(extra);
            for(var bouquet:more){if(bouquet.ref().equals(group.ref()))continue;try{for(var service:c.channels(bouquet))unique.putIfAbsent(service.ref(),service);}catch(Exception ignored){}}
            return new GroupData(primary,new ArrayList<>(unique.values()));
        },data->{if(groupTicket!=ticket)return;
            channels.addAll(allGroups?data.all():data.primary());stageServices.clear();for(var service:data.all())stageServices.put(service.ref(),service);
            stageChannels=NetworkChannels.adapt(data.all());networkLogos.reset(stageChannels,c.address.host());fetchPicons(ticket,c,data.all());
            guideRead.clear();followNames();
            syncStage();stage.browse(false);notification="";render();if(resume)playLast();
            ReceiverClient.Service first=channels.stream().filter(ReceiverClient.Service::playable).findFirst().orElse(null);
            if(first!=null&&compact)select(first);else fillVisibleGuide(ticket,stageChannels.subList(0,Math.min(7,stageChannels.size())));
            // After the list, which must not wait for it.
            guidesRead=1;refreshGuide();
        },e->{if(ticket!=groupTicket)return;channelError=reason(e);notification=channelError;render();});}
    private void fetchPicons(int ticket,ReceiverClient c,List<ReceiverClient.Service> channels){
        for(ReceiverClient.Service service:channels){
            if(!service.playable()||ReceiverClient.piconPath(service).isEmpty())continue;
            logoIo.execute(()->{if(ticket!=groupTicket)return;try{Bitmap bitmap=NetworkLogos.decode(c.picon(service));ui.post(()->{if(!closed&&ticket==groupTicket&&client==c&&bitmap!=null){networkLogos.receiver("enigma:"+service.ref(),bitmap);redrawStage();}});}catch(Exception ignored){}});
        }
    }
    private String preference(String key){return "network-"+key+"-"+(client==null?"none":client.address.base());}
    private NetworkCatalogue.Order order(){try{return NetworkCatalogue.Order.valueOf(saved.getString(preference("order"),"RECEIVER"));}catch(Exception e){return NetworkCatalogue.Order.RECEIVER;}}
    private List<Channel> ordered(){List<Channel> list=NetworkCatalogue.ordered(stageChannels,order(),Favourites.read(saved.getString(preference("custom-order"),"")));List<Channel> numbered=new ArrayList<>();int n=0;for(Channel channel:list)numbered.add(channel.as(Integer.toString(++n),channel.name()));return numbered;}
    private List<String> chosen(){String legacy="network-favourites-"+(client==null?"none":client.address.host());String raw=saved.getString(preference("favourites"),saved.getString(legacy,""));return Favourites.read(raw);}
    private void syncStage(){stage.region(saved.getString(preference("ct1-region"),""));stage.channels(ordered(),chosen());stage.guides(guides.all());stage.sort(switch(order()){case RECEIVER->"přijímače";case ALPHABET->"A–Z";case CUSTOM->"vlastní";});redrawStage();}
    private void restoreCatalogueView(){try{stage.selection(NetworkStage.View.valueOf(saved.getString(preference("view"),"ALL")),saved.getString(preference("mux"),""));}catch(Exception e){stage.selection(NetworkStage.View.ALL,"");}}
    private void persistCatalogueView(){saved.edit().putString(preference("view"),stage.view().name()).putString(preference("mux"),stage.muxId()).apply();}
    private String orderName(){return switch(order()){case RECEIVER->"Pořadí přijímače";case ALPHABET->"Abecedně A–Z";default->"Vlastní pořadí";};}
    private void orderDialog(){
        List<Menu.Row> rows=new ArrayList<>();String[] names={"Pořadí přijímače","Abecedně A–Z","Vlastní pořadí"};String own="SROVNAT PODLE SEBE",whole="POŘADÍ V SEZNAMU";
        String[] titles={"Srovnat kanály","Srovnat oblíbené","Srovnat rádia"};
        for(NetworkStage.Rows one:List.of(NetworkStage.Rows.MAIN,NetworkStage.Rows.FAVOURITES,NetworkStage.Rows.RADIOS)){
            int count=listed(one,stageChannels).size();String title=titles[one.ordinal()];
            if(count>1)rows.add(row(own,title,"OK na kartách: 1, 2, 3… · celkem "+count,Menu.Mark.NONE,()->arrange(one,title+" podle sebe")));
        }
        for(int i=0;i<names.length;i++){NetworkCatalogue.Order one=NetworkCatalogue.Order.values()[i];rows.add(row(whole,names[i],i==2?"podle toho, jak jste je srovnali":"",mark(order()==one),()->{saved.edit().putString(preference("order"),one.name()).apply();syncStage();}));}
        rows.add(row(whole,"Vymazat vlastní pořadí","Oblíbené a stanice zůstanou",Menu.Mark.NONE,()->new AlertDialog.Builder(this).setTitle("Vymazat uložené vlastní pořadí?").setMessage("Oblíbené a stanice zůstanou beze změny.").setPositiveButton("Vymazat",(x,y)->{saved.edit().remove(preference("custom-order")).remove(preference("numbered-MAIN")).remove(preference("numbered-RADIOS")).putString(preference("order"),"RECEIVER").apply();syncStage();redrawStage();}).setNegativeButton("Zrušit",null).show()));
        open("Řazení kanálů","",rows);
    }
    private void chooseRegion(){
        List<Channel> options=NetworkCatalogue.regions(stageChannels);
        if(options.isEmpty()){announce("Přijímač nenabídl regionální variantu ČT1.");return;}
        String preferred=saved.getString(preference("ct1-region"),"");boolean known=options.stream().anyMatch(c->c.key().equals(preferred));
        List<Menu.Row> rows=new ArrayList<>();rows.add(row("","Automaticky","přednost má Praha a Čechy",mark(!known),()->region("")));
        for(Channel c:options)rows.add(row("",c.name(),stageServices.get(NetworkChannels.ref(c)).identity(),mark(c.key().equals(preferred)),()->region(c.key())));
        open("Region ČT1","Který se ukáže jako hlavní ČT1",rows);
    }
    private void region(String key){saved.edit().putString(preference("ct1-region"),key).apply();syncStage();}
    /** All channels with the order somebody made, or as they are shown when there is none yet. */
    private List<Channel> ownOrder(){List<String> own=Favourites.read(saved.getString(preference("custom-order"),""));return own.isEmpty()?ordered():NetworkCatalogue.ordered(stageChannels,NetworkCatalogue.Order.CUSTOM,own);}
    private List<Channel> listed(NetworkStage.Rows rows,List<Channel> all){return switch(rows){
        case FAVOURITES->Favourites.of(Channel.of(all,Channel.Kind.TV),chosen());
        case RADIOS->Channel.of(all,Channel.Kind.RADIO);
        default->NetworkCatalogue.mainTV(all,saved.getString(preference("ct1-region"),""));};}
    private List<String> picked(NetworkStage.Rows rows){return Favourites.read(saved.getString(preference("numbered-"+rows),""));}
    private void picked(NetworkStage.Rows rows,List<String> keys){saved.edit().putString(preference("numbered-"+rows),Favourites.save(keys)).apply();}
    private void arrange(NetworkStage.Rows rows,String title){
        List<Channel> list=listed(rows,ownOrder());
        stage.arrange(new Arranging(title,rows,list,NetworkCatalogue.numbered(list,picked(rows))));redrawStage();
    }
    private void arranged(){
        Arranging cards=stage.arranging();List<String> keys=new ArrayList<>();for(Channel c:cards.numbered())keys.add(c.key());
        picked(cards.rows(),keys);keepOrder(cards.rows(),ownOrder(),cards.order());
    }
    private void keepOrder(NetworkStage.Rows rows,List<Channel> all,List<Channel> list){
        if(rows==NetworkStage.Rows.FAVOURITES){List<String> keys=new ArrayList<>();for(Channel c:list)keys.add(c.key());saved.edit().putString(preference("favourites"),Favourites.save(NetworkCatalogue.keeping(keys,chosen()))).apply();}
        else {List<String> keys=rows==NetworkStage.Rows.MAIN?NetworkCatalogue.main(all,list):NetworkCatalogue.within(all,list);
            saved.edit().putString(preference("custom-order"),Favourites.save(NetworkCatalogue.keeping(keys,Favourites.read(saved.getString(preference("custom-order"),""))))).putString(preference("order"),"CUSTOM").apply();}
        syncStage();
    }
    /** One channel was carried elsewhere: into the numbered ones it gets a number, out of them it loses it. */
    private void moved(Channel channel){
        NetworkStage.Rows rows=stage.listed();List<Channel> list=new ArrayList<>(stage.lifted());
        if(rows!=NetworkStage.Rows.MULTIPLEX){
            // Another order on the screen than the numbered one: those numbers are gone with it.
            List<String> keys=rows!=NetworkStage.Rows.FAVOURITES&&order()!=NetworkCatalogue.Order.CUSTOM?new ArrayList<>():picked(rows);
            int count=NetworkCatalogue.numbered(listed(rows,ordered()),keys);keys.remove(channel.key());if(stage.liftedAt()<count)keys.add(channel.key());
            picked(rows,keys);
        }
        keepOrder(rows,ordered(),list);
    }
    /** A station that moved to another multiplex has a new address: it is found by its name and keeps its place. */
    private void followNames(){
        Map<String,String> names=new LinkedHashMap<>();
        for(String line:Favourites.read(saved.getString(preference("names"),""))){String[] parts=line.split("\t",2);if(parts.length==2)names.put(parts[0],parts[1]);}
        SharedPreferences.Editor edit=saved.edit();
        for(String kept:new String[]{"custom-order","favourites","numbered-MAIN","numbered-FAVOURITES","numbered-RADIOS","ct1-region"}){
            String raw=saved.getString(preference(kept),"");if(raw.isEmpty())continue;
            edit.putString(preference(kept),Favourites.save(NetworkCatalogue.followed(Favourites.read(raw),names,stageChannels)));
        }
        for(Channel c:stageChannels)names.put(c.key(),c.name());
        List<String> lines=new ArrayList<>();names.forEach((key,name)->lines.add(key+"\t"+name));
        edit.putString(preference("names"),Favourites.save(lines)).apply();
    }
    private void forgetGuides(){guides=new GuideMemory();guideRead.clear();guidesRead=0;}
    private void learn(Map<String,List<ReceiverClient.Programme>> read){
        long now=System.currentTimeMillis();if(!read.isEmpty())guidesRead=now;
        for(var entry:read.entrySet())guides.learn("enigma:"+entry.getKey(),NetworkChannels.guide(entry.getValue()),now);
        stage.guides(guides.all());
    }
    /** The receiver learns new programmes all day; without this the guide would run out while watching. */
    private void refreshGuide(){
        long now=System.currentTimeMillis();ReceiverClient c=client;ReceiverClient.Service group=selectedGroup;int ticket=groupTicket;
        if(c==null||group==null||guidesRead==0||now-guidesRead<GUIDE_EVERY)return;
        guidesRead=now;
        task(guideIo,()->c.batchGuide(group),read->{if(ticket==groupTicket){learn(read);redrawStage();}},e->{});
        Channel watched=stage.current();if(watched!=null)fillVisibleGuide(ticket,List.of(watched));
    }
    private void fillVisibleGuide(int ticket,List<Channel> visible){
        ReceiverClient c=client;long now=System.currentTimeMillis();
        for(Channel channel:visible){
            Long read=guideRead.get(channel.key());ReceiverClient.Service service=stageServices.get(NetworkChannels.ref(channel));
            if(service==null||read!=null&&now-read<GUIDE_WHOLE)continue;
            guideRead.put(channel.key(),now);
            task(()->c.epg(service),data->{if(ticket==groupTicket){learn(Map.of(service.ref(),data));redrawStage();}},e->guideRead.remove(channel.key(),now));
        }
    }
    private void renderStage(){
        boolean plays=overlayView!=null&&playback!=null&&playback.getParent()==root;
        if(!plays){stageView=null;state=null;root.removeAllViews();root.setBackgroundResource(R.drawable.backdrop);}
        stage.badge(snapshot==null?"Enigma2":snapshot.device().optString("model","Enigma2"),selectedGroup==null?"":allGroups?"Všechny skupiny":selectedGroup.name(),notification);if(stage.isReceiverTab())syncSettings();
        // The picture goes on, large or small, and its own overlay draws the pages.
        if(plays){redrawStage();return;}
        stageView=new NetworkStageView(this,stage,networkLogos);root.addView(stageView,new FrameLayout.LayoutParams(MATCH,MATCH));stageView.requestFocus();}
    private void redrawStage(){
        // The station's own banner would show through our panels.
        if(web!=null&&stage!=null)web.covered(stage.over()!=NetworkStage.Over.NONE||stage.menu()!=null||stage.about()!=null);
        if(stage!=null&&stage.isReceiverTab())syncSettings();
        place();
        if(stageView!=null)stageView.invalidate();if(overlayView!=null)overlayView.invalidate();}
    private Channel networkChannel(ReceiverClient.Service service){Channel visible=stage.byKey("enigma:"+service.ref());if(visible!=null)return visible;for(Channel c:NetworkCatalogue.numberedViews(ordered(),saved.getString(preference("ct1-region"),"")))if(NetworkChannels.ref(c).equals(service.ref()))return c;return null;}
    /** The page with everything that can be set. */
    private void manage(){if(page!=0){show(0);}stage.homeTab();if(stageView==null)renderStage();redrawStage();}
    private static Menu.Row row(String section,String title,String detail,Menu.Mark mark,Runnable run){return new Menu.Row(section,title,detail,mark,run);}
    private static Menu.Mark mark(boolean chosen){return chosen?Menu.Mark.CHOSEN:Menu.Mark.OTHER;}
    private void open(String title,String sub,List<Menu.Row> rows){stage.menu(new Menu(title,sub,"OK vybrat · Zpět zavřít",rows));redrawStage();}
    private void syncSettings(){
        String picture="OBRAZ A ZVUK",channel="KANÁLY",box="PŘIJÍMAČ";boolean described=saved.getBoolean("described",false);
        String region=saved.getString(preference("ct1-region"),"");Channel chosen=null;for(Channel c:stageChannels)if(c.key().equals(region))chosen=c;
        List<Menu.Row> rows=new ArrayList<>();
        rows.add(row(picture,"Vylepšení obrazu",switch(sharpMode()){case OFF->"Vypnuto";case ON->"Zapnuto pro kanály 540p";default->"Porovnání vlevo a vpravo";},Menu.Mark.NONE,this::pictureDialog));
        rows.add(row(picture,"Popis pro nevidomé",described?"Zapnutý, kde ho stanice vysílá":"Vypnutý",described?Menu.Mark.ON:Menu.Mark.OFF,()->describe(!described)));
        rows.add(row(channel,"Skupina kanálů",allGroups||selectedGroup==null?"Všechny skupiny":selectedGroup.name(),Menu.Mark.NONE,this::chooseGroup));
        rows.add(row(channel,"Řazení",orderName(),Menu.Mark.NONE,this::orderDialog));
        rows.add(row(channel,"Region ČT1",chosen==null?"Automaticky":chosen.name(),Menu.Mark.NONE,this::chooseRegion));
        rows.add(row(channel,"Obnovit seznam","Po novém ladění přijímače",Menu.Mark.NONE,this::reloadCatalogue));
        rows.add(row(box,"Ovladač přijímače","Jeho obrazovka, menu a ladění",Menu.Mark.NONE,()->show(3)));
        rows.add(row(box,"Stav a signál","Tunery a údaje přijímače",Menu.Mark.NONE,()->show(2)));
        rows.add(row(box,"Nahrávky a časovače","Jen k prohlížení",Menu.Mark.NONE,()->show(4)));
        rows.add(row(box,"Připojení",client==null?"Nepřipojeno":saved.getString("address",""),Menu.Mark.NONE,()->show(5)));
        rows.add(row(box,"Anténa tohoto zařízení","Vlastní tuner, když ho má",Menu.Mark.NONE,this::aerial));
        stage.settings(rows,!notification.isEmpty()?notification:"Připojeno  ·  "+stageServices.size()+" stanic");
    }
    private void aerial(){new AlertDialog.Builder(this).setTitle("Anténa tohoto zařízení").setMessage("Otevřít režim s vlastním tunerem televizoru? Tuner se otevře až při výběru kanálu.").setPositiveButton("Otevřít",(d,w)->startActivity(new Intent(this,TvActivity.class))).setNegativeButton("Zrušit",null).show();}
    private void stationMenu(Channel channel){
        ReceiverClient.Service service=stageServices.get(NetworkChannels.ref(channel));if(service==null)return;
        List<String> current=chosen();boolean liked=current.contains(channel.key());
        List<Menu.Row> rows=new ArrayList<>();Menu.Mark none=Menu.Mark.NONE;String seen="STANICE",list="SEZNAM";
        rows.add(row(seen,"Přehrát","",none,()->requestPlay(service)));
        rows.add(row(seen,"O pořadu","Popis a co bude dál",none,()->stage.tell(channel)));
        if(channel.kind()==Channel.Kind.TV)rows.add(row(seen,"Oblíbená",liked?"Je mezi oblíbenými":"Není mezi oblíbenými",liked?Menu.Mark.ON:Menu.Mark.OFF,()->{List<String> next=new ArrayList<>(current);if(!next.remove(channel.key()))next.add(channel.key());saved.edit().putString(preference("favourites"),Favourites.save(next)).apply();syncStage();}));
        if(Names.region(Names.clean(channel.name()))!=null)rows.add(row(seen,"Region ČT1","",none,this::chooseRegion));
        rows.add(row(seen,"Přepnout přímo přijímač","Změní stanici na boxu, ne tady",none,()->requestZap(service)));
        rows.add(row(list,"Přesunout v seznamu","šipkami nahoru a dolů, OK položí",none,()->stage.lift(channel)));
        rows.add(row(list,"Řazení kanálů",orderName(),none,this::orderDialog));
        rows.add(row(list,"Skupina kanálů","",none,this::chooseGroup));
        open(channel.name(),"",rows);
    }
    private boolean stageKeys(){return stageView!=null&&stageView.getParent()==root||overlayView!=null&&overlayView.getParent()==playback;}
    private void stageAction(NetworkStage.Act action){switch(action.what()){
        case PLAY->{ReceiverClient.Service service=stageServices.get(NetworkChannels.ref(action.channel()));if(service!=null)requestPlay(service);}
        case BROWSE->shrink();
        case EXIT->finish();
        case MENU->stationMenu(action.channel());
        case TRACKS->tracksDialog();
        case MANAGE->manage();
        case ORDER->orderDialog();
        case HBBTV->pressRed();
        case ARRANGED->arranged();
        case MOVED->moved(action.channel());
        case VIEW_CHANGED->persistCatalogueView();
        default->{if(stage.isReceiverTab()){}else if(stage.playing()!=null&&stage.over()==NetworkStage.Over.INFO){ui.removeCallbacks(hideOverlay);ui.postDelayed(hideOverlay,5000);}Channel selected=stage.focused();if(selected!=null)fillVisibleGuide(groupTicket,List.of(selected));
            // The guide of the group knows only television.
            if(stage.radiosOpen())fillVisibleGuide(groupTicket,stage.radios());}
    }redrawStage();}
    @Override public boolean dispatchKeyEvent(KeyEvent event){int code=event.getKeyCode();boolean down=event.getAction()==KeyEvent.ACTION_DOWN;
        if(consumeUp==code&&!down){consumeUp=-1;return true;}
        if(stage!=null&&stage.menu()!=null&&stageKeys()&&toMenu(event,code))return true;
        if(live!=null&&web!=null&&toPage(event,code))return true;
        int digit=Keys.digit(code);
        // A coloured key before the page has come says so instead of doing nothing.
        if(code==KeyEvent.KEYCODE_PROG_RED&&live!=null&&stageKeys()&&!stage.busy()){if(down&&event.getRepeatCount()==0)pressRed();return true;}
        if(digit>=0&&stageKeys()){if(down&&event.getRepeatCount()==0){stage.digit(digit);redrawStage();ui.removeCallbacks(numbered);ui.postDelayed(numbered,TYPING);}return true;}
        if(directMode&&page==3&&!localDialog)return directKey(event);
        if(stageKeys()){Keys.Key key=Keys.of(code);if(playbackPending&&key==Keys.Key.OK){stageOkDown=false;return true;}if(key==Keys.Key.BACK&&down&&playbackPending){stopPlayback(true);return true;}if(key==null)return super.dispatchKeyEvent(event);if(key==Keys.Key.OK){if(down&&event.getRepeatCount()==0){cancelStageHold();stageOkDown=true;if(stage.hbbHoldAvailable()&&live!=null)ui.postDelayed(stageHoldFeedback,HOLD_OK_MS);}else if(down&&stageOkDown&&(event.isLongPress()||event.getEventTime()-event.getDownTime()>=HOLD_OK_MS)){stageHeld=true;stageHoldFeedback.run();}else if(!down){boolean accepted=stageOkDown;boolean held=stageHeld||event.getEventTime()-event.getDownTime()>=HOLD_OK_MS;cancelStageHold();if(accepted&&!event.isCanceled())stageAction(stage.key(held?Keys.Key.HOLD:Keys.Key.OK,System.currentTimeMillis()));}}else if(down&&(event.getRepeatCount()==0||key!=Keys.Key.BACK)){cancelStageHold();stageAction(stage.key(key,System.currentTimeMillis()));}return true;}
        return super.dispatchKeyEvent(event);
    }
    private void select(ReceiverClient.Service service){int t=++epgTicket;selected=service;programmes.clear();epgError="";render();ReceiverClient c=client;if(!service.playable())return;task(()->c.epg(service),v->{if(epgTicket!=t)return;programmes.addAll(v);if(playback==null&&(page==0||page==1))render();},e->{if(epgTicket!=t)return;epgError=reason(e);if(playback==null&&(page==0||page==1))render();});}
    /** After receiver-side rescan, reload both bouquet listing and current channel membership. No retune command. */
    private void reloadCatalogue(){if(client==null)return;ReceiverClient c=client;ReceiverClient.Service previous=selectedGroup;announce("Obnovuji skupiny a stanice z přijímače…");task(c::bouquets,v->{groups.clear();groups.addAll(v);page=0;exitDirect(false);stopScreen();remoteArmed=false;if(defaultCatalogue)allGroups=NetworkCatalogue.currentGroup(groups,false)==null;ReceiverClient.Service group=defaultCatalogue?initialGroup():groups.stream().filter(x->previous!=null&&x.ref().equals(previous.ref())).findFirst().orElse(initialGroup());if(group!=null)loadGroup(group);else{channels.clear();programmes.clear();selectedGroup=null;selected=null;announce("Přijímač nenabídl žádné skupiny.");render();}},e->announce(reason(e)));}
    private void chooseGroup(){
        if(groups.isEmpty()){announce("Přijímač neposkytl žádné skupiny.");return;}
        List<Menu.Row> rows=new ArrayList<>();rows.add(row("","Všechny skupiny","",mark(allGroups),()->group(true,initialGroup())));
        for(var g:groups)rows.add(row("",g.name(),"",mark(!allGroups&&selectedGroup!=null&&g.ref().equals(selectedGroup.ref())),()->group(false,g)));
        if(stageView==null&&overlayView==null){show(0);}open("Skupina kanálů","Tak, jak je má přijímač",rows);
    }
    private void group(boolean every,ReceiverClient.Service group){defaultCatalogue=false;allGroups=every;loadGroup(group);}
    private ReceiverClient.Programme now(){long t=Instant.now().getEpochSecond();return programmes.stream().filter(p->p.start()<=t&&p.end()>t).findFirst().orElse(null);}
    private String time(long sec){return DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochSecond(sec));}
    private void tvPage(){if(!requireReceiver())return;head("Živé vysílání","Původní obraz z Enigmy · OK vybere, další OK přehraje · výběr nepřepíná box");pair(content,(selectedGroup==null?"Vybrat skupinu":"▾  "+selectedGroup.name()),this::chooseGroup,"Obnovit stanice",this::reloadCatalogue);gap(content,8);
        LinearLayout layout=compact?vert():horiz();content.addView(layout,new LinearLayout.LayoutParams(MATCH,WRAP));LinearLayout list=vert(), detail=vert();if(compact){layout.addView(list,new LinearLayout.LayoutParams(MATCH,WRAP));}else{ScrollView listScroll=new ScrollView(this);listScroll.setFillViewport(false);listScroll.addView(list,new ScrollView.LayoutParams(MATCH,WRAP));layout.addView(listScroll,new LinearLayout.LayoutParams(0,dp(360),5));}if(!compact){View spacer=new View(this);layout.addView(spacer,new LinearLayout.LayoutParams(dp(10),1));}layout.addView(detail,compact?new LinearLayout.LayoutParams(MATCH,WRAP):new LinearLayout.LayoutParams(0,WRAP,4));
        if(compact){layout.removeView(detail);layout.addView(detail,0);}
        LinearLayout hero=card(detail);hero.addView(label("VYBRANÁ STANICE",12,ACCENT,true));gap(hero,8);hero.addView(label(selected==null?"Vyberte stanici":selected.name(),26,INK,true));if(selected!=null){hero.addView(label(selected.identity(),12,MUTED,false));gap(hero,6);ReceiverClient.Programme now=now();hero.addView(label(now==null?"Program se načte, pokud ho přijímač poskytuje.":time(now.start())+"–"+time(now.end())+"  "+now.title(),16,INK,true));if(now!=null){TextView summary=label(now.description(),13,MUTED,false);summary.setMaxLines(2);summary.setEllipsize(android.text.TextUtils.TruncateAt.END);hero.addView(summary);}
            if(selected.playable()){addButton(hero,"▶  Přehrát zde",()->requestPlay(selected));pair(hero,"Program",()->show(1),"Přepnout box",()->requestZap(selected));}else hero.addView(label("Datová či IPTV služba není ve verzi 0.1 podporována pro DVB streaming.",13,WARN,false));}
        LinearLayout l=card(list);l.addView(label("STANICE · "+channels.size(),13,ACCENT,true));if(!channelError.isEmpty())l.addView(label(channelError,14,WARN,false));if(channels.isEmpty())l.addView(label("Vyberte skupinu kanálů.",14,MUTED,false));
        int number=0;for(ReceiverClient.Service s:channels){number++;final String title=String.format(Locale.ROOT,"%02d  %s",number,s.name());Button b=button(title,()->{if(s.equals(selected)&&s.playable())requestPlay(s);else select(s);});b.setTag("channel:"+s.ref());b.setGravity(Gravity.CENTER_VERTICAL|Gravity.LEFT);if(s.equals(selected))b.setTextColor(ACCENT);if(!s.playable())b.setTextColor(MUTED);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(MATCH,dp(49));p.topMargin=dp(5);l.addView(b,p);}
    }
    private void guidePage(){if(!requireReceiver())return;head("Televizní program","EPG načtené z přijímače · bez internetu");LinearLayout c=card(content);c.addView(label(selected==null?"Nebyla vybrána stanice":selected.name(),22,INK,true));pair(c,"Vybrat stanici",()->show(0),"Obnovit program",()->{if(selected!=null)select(selected);});if(!epgError.isEmpty())c.addView(label(epgError,14,WARN,false));if(programmes.isEmpty())c.addView(label("Program není k dispozici nebo se načítá.",14,MUTED,false));long t=Instant.now().getEpochSecond();int count=0;for(ReceiverClient.Programme p:programmes){if(p.end()<t)continue;if(count++>=100)break;LinearLayout item=card(content);boolean running=p.start()<=t&&p.end()>t;item.addView(label((running?"NYNÍ · ":"")+DateTimeFormatter.ofPattern("EEE d. M.",new Locale("cs","CZ")).withZone(ZoneId.systemDefault()).format(Instant.ofEpochSecond(p.start()))+"  "+time(p.start())+"–"+time(p.end()),12,running?OK:ACCENT,true));item.addView(label(p.title(),18,INK,true));if(!p.description().isEmpty())item.addView(label(p.description(),13,MUTED,false));}}
    private void receiverPage(){if(!requireReceiver())return;head("Přijímač","Živá diagnostika OpenWebif · žádné změny nastavení");addButton(content,"Obnovit údaje",this::refreshSnapshot);gap(content,10);if(snapshot==null)return;JSONObject d=snapshot.device(),s=snapshot.signal(),current=snapshot.current().optJSONObject("info"),state=snapshot.state();LinearLayout c=card(content);c.addView(label(d.optString("brand")+" "+d.optString("model"),23,INK,true));gap(c,8);field(c,"Firmware",d.optString("imagedistro")+" "+d.optString("imagever"));field(c,"Enigma2 / OpenWebif",d.optString("enigmaver")+" / "+d.optString("webifver"));field(c,"Čipset / jádro",d.optString("chipset")+" / "+d.optString("kernelver"));field(c,"Operační paměť",d.optString("mem3"));field(c,"Doba běhu",d.optString("uptime"));field(c,"Nahrává / streamuje",status(state,"isRecording")+" / "+status(state,"isStreaming"));field(c,"Transkódování na boxu",d.has("transcoding")?(d.optBoolean("transcoding")?"Ano":"Ne"):"Nezjištěno");
        LinearLayout signal=card(content);signal.addView(label("Signál aktuálně naladěného tuneru",20,INK,true));gap(signal,8);if(s.length()==0)signal.addView(label("API signálu není dostupné.",14,WARN,false));else{field(signal,"Tuner",s.optString("tunernumber")+" · "+s.optString("tunertype"));field(signal,"SNR",s.optString("snr","—")+" % · "+s.optString("snr_db","—")+" dB");field(signal,"AGC / BER",s.optString("agc","—")+" % / "+s.optString("ber","—"));}
        JSONArray ar=d.optJSONArray("tuners");if(ar!=null)for(int i=0;i<ar.length();i++){JSONObject tuner=ar.optJSONObject(i);if(tuner==null)continue;LinearLayout t=card(content);t.addView(label(tuner.optString("name","Tuner"),19,INK,true));field(t,"Typ",tuner.optString("type"));field(t,"Živé vysílání",tuner.optString("live").isEmpty()?"Bez uvedené služby":tuner.optString("live"));field(t,"Nahrávání",tuner.optString("rec").isEmpty()?"Neposkytuje aktivní nahrávku":tuner.optString("rec"));}
        if(current!=null){LinearLayout x=card(content);x.addView(label("Právě na přijímači",20,INK,true));field(x,"Stanice",current.optString("name"));field(x,"Poskytovatel",current.optString("provider"));field(x,"SID / TSID / ONID",current.optString("sid")+" / "+current.optString("tsid")+" / "+current.optString("onid"));field(x,"Video PID / Audio PID / PCR",current.optString("vpid")+" / "+current.optString("apid")+" / "+current.optString("pcrpid"));field(x,"Video rozměry",current.optString("width")+" × "+current.optString("height"));field(x,"Audio / titulky",count(snapshot.audio(),"tracklist")+" / "+count(snapshot.subtitles(),"subtitlelist"));field(x,"Service reference",current.optString("ref"));}
    }
    private String status(JSONObject j,String key){if(!j.has(key))return "Nezjištěno";return j.optBoolean(key,false)||"true".equalsIgnoreCase(j.optString(key))?"Ano":"Ne";}
    private String count(JSONObject j,String key){JSONArray a=j.optJSONArray(key);return a==null?"—":Integer.toString(a.length());}
    private void refreshSnapshot(){ReceiverClient c=client;if(c==null)return;announce("Obnovuji diagnostiku…");task(c::snapshot,v->{snapshot=v;notification="Diagnostika obnovena.";render();},e->announce(reason(e)));}
    private void remotePage(){if(!requireReceiver())return;head("Dálkové ovládání","Náhled OSD · dokud režim neaktivujete, šipky ovládají pouze aplikaci");LinearLayout split=compact?vert():horiz();content.addView(split,new LinearLayout.LayoutParams(MATCH,WRAP));LinearLayout left=vert(),right=vert();if(compact){split.addView(left,new LinearLayout.LayoutParams(MATCH,WRAP));split.addView(right,new LinearLayout.LayoutParams(MATCH,WRAP));}else{split.addView(left,new LinearLayout.LayoutParams(0,WRAP,7));split.addView(new View(this),new LinearLayout.LayoutParams(dp(12),1));split.addView(right,new LinearLayout.LayoutParams(0,WRAP,4));}
        LinearLayout c=card(left);osd=new ImageView(this);osd.setScaleType(ImageView.ScaleType.FIT_CENTER);osd.setBackground(box(0xff000000,12,LINE,1));osd.setContentDescription("Aktuální snímek obrazovky přijímače");c.addView(osd,new LinearLayout.LayoutParams(MATCH,dp(compact?200:225)));if(screen!=null)osd.setImageBitmap(screen);remoteNote=label(screen==null?"Náhled OSD · načtěte snímek":"Náhled OSD · snímek přijímače",12,MUTED,false);c.addView(remoteNote);pair(c,"Načíst snímek",()->fetchScreen(true),"Obnovit katalog",this::reloadCatalogue);
        LinearLayout keys=card(right);keys.addView(label("PŘÍMÉ OVLÁDÁNÍ",11,0xff5cc8ff,true));keys.addView(label("Ovladač projektoru jako ovladač Enigmy",20,INK,true));gap(keys,6);keys.addView(label("Při aktivaci šipky a OK míří přímo do boxu. Podržení Zpět vrátí ovládání aplikaci; podržení OK otevře MENU a barevná tlačítka. Bez HDMI.",14,MUTED,false));addButton(keys,"Ovládat přijímač",this::confirmDirect);gap(keys,8);keys.addView(label("Ladění: otevřete MENU a přejděte k nastavení tuneru. Automatický sken není ověřen; po dokončení obnovte katalog.",12,MUTED,false));
    }
    private void confirmDirect(){if(client==null)return;new AlertDialog.Builder(this).setTitle("Převzít dálkové ovládání přijímače?").setMessage("Od této chvíle šipky, OK, Zpět a další klávesy posílají skutečné příkazy do Enigmy. Dlouhé Zpět režim ihned ukončí. Podržení OK nabídne chybějící tlačítka. Režim se nikdy neaktivuje sám. Pokračujte jen když přijímač nikdo nepoužívá.").setPositiveButton("Ovládat přijímač",(d,w)->{remoteEpoch++;remoteArmed=true;directMode=true;liveScreen=true;remoteKeyHeld=false;renderDirect();ui.removeCallbacks(poll);ui.post(poll);}).setNegativeButton("Zrušit",null).show();}
    private void renderDirect(){if(closed||!directMode)return;stageView=null;root.removeAllViews();LinearLayout direct=vert();direct.setPadding(dp(28),dp(13),dp(28),dp(12));root.addView(direct,new FrameLayout.LayoutParams(MATCH,MATCH));LinearLayout h=horiz();h.setGravity(Gravity.CENTER_VERTICAL);LinearLayout text=vert();text.addView(label("●  OVLÁDÁTE PŘIJÍMAČ",16,0xffffca88,true));text.addView(label(snapshot==null?"Enigma2":snapshot.device().optString("model","Enigma2"),17,INK,true));h.addView(text,new LinearLayout.LayoutParams(0,WRAP,1));Button exit=button("Ukončit ovládání",()->exitDirect(true));exit.setFocusable(false);h.addView(exit,new LinearLayout.LayoutParams(dp(180),dp(44)));direct.addView(h,new LinearLayout.LayoutParams(MATCH,dp(58)));gap(direct,8);
        osd=new ImageView(this);osd.setScaleType(ImageView.ScaleType.FIT_CENTER);osd.setBackground(box(Color.BLACK,10,LINE,1));osd.setContentDescription("Obrazovka Enigmy – přímé ovládání");if(screen!=null)osd.setImageBitmap(screen);direct.addView(osd,new LinearLayout.LayoutParams(MATCH,0,1));remoteNote=label("Snímek OSD · obnovuje se automaticky",12,MUTED,false);direct.addView(remoteNote);gap(direct,6);LinearLayout footer=horiz();footer.setGravity(Gravity.CENTER_VERTICAL);TextView hint=label("↑↓←→  OK → box    ·    Zpět → box\nPodržet OK → MENU, barvy   |   Podržet Zpět → ukončit",14,INK,true);footer.addView(hint,new LinearLayout.LayoutParams(0,WRAP,1));Button local=button("MENU / barvy",this::localRemoteKeys);local.setFocusable(false);footer.addView(local,new LinearLayout.LayoutParams(dp(160),dp(45)));direct.addView(footer,new LinearLayout.LayoutParams(MATCH,dp(55)));direct.setFocusableInTouchMode(true);direct.requestFocus();}
    private void exitDirect(boolean draw){if(!directMode&&!remoteArmed)return;directMode=false;remoteArmed=false;remoteEpoch++;localDialog=false;remoteKeyHeld=false;stopScreen();if(draw){page=3;render();}}
    private void localRemoteKeys(){if(!directMode||localDialog)return;localDialog=true;String[] names={"MENU / ladění","INFO","Červená","Zelená","Žlutá","Modrá","CH +","CH −","Ukončit přímé ovládání"};ReceiverClient.Key[] keys={ReceiverClient.Key.MENU,ReceiverClient.Key.INFO,ReceiverClient.Key.RED,ReceiverClient.Key.GREEN,ReceiverClient.Key.YELLOW,ReceiverClient.Key.BLUE,ReceiverClient.Key.CHANNEL_UP,ReceiverClient.Key.CHANNEL_DOWN};AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Klávesy přijímače – místní nabídka").setItems(names,(d,w)->{localDialog=false;if(w==keys.length)exitDirect(true);else sendKey(keys[w]);}).setNegativeButton("Zpět k OSD",null).create();dialog.setOnDismissListener(d->localDialog=false);dialog.show();}
    private boolean directKey(KeyEvent event){int code=event.getKeyCode();boolean down=event.getAction()==KeyEvent.ACTION_DOWN, dual=code==KeyEvent.KEYCODE_BACK||code==KeyEvent.KEYCODE_DPAD_CENTER||code==KeyEvent.KEYCODE_ENTER;RemoteDirectKeys.Route route=RemoteDirectKeys.route(directMode,code,false);if(route.action()==RemoteDirectKeys.Action.IGNORE)return super.dispatchKeyEvent(event);
        if(dual){if(down&&event.getRepeatCount()==0)remoteKeyHeld=false;else if(down&&(event.isLongPress()||event.getEventTime()-event.getDownTime()>500))remoteKeyHeld=true;else if(!down&&!event.isCanceled()){boolean longPress=remoteKeyHeld||event.getEventTime()-event.getDownTime()>500;applyDirect(RemoteDirectKeys.route(true,code,longPress));}return true;}
        if(down&&event.getRepeatCount()==0)applyDirect(route);return true;
    }
    private void applyDirect(RemoteDirectKeys.Route route){switch(route.action()){case COMMAND->sendKey(route.key());case LEAVE->exitDirect(true);case LOCAL_KEYS->localRemoteKeys();default->{}}}
    private void stopScreen(){liveScreen=false;screenTicket++;ui.removeCallbacks(poll);}
    private boolean screenshotBusy;
    private void fetchScreen(boolean manual){if(client==null||page!=3||screenshotBusy)return;int token=screenTicket;ReceiverClient c=client;screenshotBusy=true;if(manual&&remoteNote!=null)remoteNote.setText("Načítám snímek…");task(()->{byte[] data=c.screen();BitmapFactory.Options size=new BitmapFactory.Options();size.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(data,0,data.length,size);if(size.outWidth<1||size.outHeight<1||size.outWidth>4096||size.outHeight>2160)throw new java.io.IOException("Neplatný snímek.");Bitmap b=BitmapFactory.decodeByteArray(data,0,data.length);if(b==null)throw new java.io.IOException("Neplatný snímek.");return b;},b->{screenshotBusy=false;if(token!=screenTicket||page!=3)return;screen=b;if(osd!=null)osd.setImageBitmap(b);if(remoteNote!=null)remoteNote.setText("OSD · "+b.getWidth()+" × "+b.getHeight()+" · "+time(Instant.now().getEpochSecond()));},e->{screenshotBusy=false;if(token!=screenTicket||page!=3)return;if(remoteNote!=null)remoteNote.setText(reason(e));});}
    private void sendKey(ReceiverClient.Key key){if(!directMode||!remoteArmed||client==null||page!=3)return;ReceiverClient c=client;int epoch=remoteEpoch;task(()->{if(!directMode||epoch!=remoteEpoch)return false;c.command(key);return true;},v->{if(!v||epoch!=remoteEpoch||!directMode)return;if(remoteNote!=null)remoteNote.setText("Příkaz "+key.name()+" přijat.");ui.postDelayed(()->fetchScreen(false),250);},e->{if(epoch==remoteEpoch&&directMode&&remoteNote!=null)remoteNote.setText("Příkaz odmítnut: "+reason(e));});}
    private void requestZap(ReceiverClient.Service selected){new AlertDialog.Builder(this).setTitle("Přepnout přímo přijímač?").setMessage(selected.name()+" · změní skutečnou stanici na boxu. Nejde o přehrávání na tomto zařízení.").setPositiveButton("Přepnout box",(d,w)->{ReceiverClient c=client;task(()->{c.zap(selected);return true;},v->announce("Přijímač přepnut · "+selected.name()),e->announce(reason(e)));}).setNegativeButton("Zrušit",null).show();}
    private void recordingsPage(){if(!requireReceiver())return;head("Nahrávky a časovače","Pouze čtení dostupných údajů · nic se nemaže ani nenahrává automaticky");LinearLayout c=card(content);c.addView(label("Časovače",20,INK,true));field(c,"Počet",snapshot==null?"—":count(snapshot.timers(),"timers"));if(snapshot!=null){JSONArray ar=snapshot.timers().optJSONArray("timers");if(ar!=null)for(int i=0;i<ar.length()&&i<100;i++){JSONObject t=ar.optJSONObject(i);if(t!=null)c.addView(label(t.optString("name")+" · "+t.optString("servicename"),16,INK,false));}}addButton(c,"Obnovit časovače",this::refreshSnapshot);LinearLayout list=card(content);list.addView(label("Nahrávky na přijímači",20,INK,true));addButton(list,"Načíst seznam",()->{ReceiverClient r=client;task(()->r.json("/api/movielist"),v->{JSONArray a=v.optJSONArray("movies");List<JSONObject> m=new ArrayList<>();if(a!=null)for(int i=0;i<a.length()&&i<1000;i++)if(a.optJSONObject(i)!=null)m.add(a.optJSONObject(i));recordings=m;recordingsLoaded=true;render();},e->announce(reason(e)));});if(recordingsLoaded){if(recordings.isEmpty())list.addView(label("Žádné nahrávky v načtené složce.",14,MUTED,false));for(JSONObject movie:recordings){gap(list,5);list.addView(label(movie.optString("eventname",movie.optString("title","Nahrávka")),16,INK,true));list.addView(label(movie.optString("description"),13,MUTED,false));}}}
    /** Asked once for this receiver, and kept. */
    private void requestPlay(ReceiverClient.Service service){
        if(!service.playable())return;
        if(live!=null&&stage.back(new Channel(0,"enigma:"+service.ref(),"",service.name(),"","",true,true,0,0,false))){enlarge();return;}
        if(agreed()){openPlayback(service);return;}
        new AlertDialog.Builder(this).setTitle("Sledovat z přijímače?")
            .setMessage("Přehrávání obsadí tuner přijímače a při změně multiplexu ho přeladí, takže se změní i stanice na jeho vlastním výstupu. Když nahrává, někomu vysílá nebo brzy začne časovač, nepřeladí se.\n\nStanice si k obrazu načtou z internetu svou stránku HbbTV, stejně jako v běžné televizi.\n\nZeptám se jen jednou.")
            .setPositiveButton("Povolit",(d,w)->{saved.edit().putBoolean(preference("agreed"),true).apply();openPlayback(service);}).setNegativeButton("Zrušit",null).show();
    }
    private boolean agreed(){return saved.getBoolean(preference("agreed"),false);}
    private void playLast(){
        resume=false;ReceiverClient.Service last=stageServices.get(saved.getString(preference("last"),""));
        if(last!=null&&agreed()&&!compact&&live==null&&!playbackPending)openPlayback(last);
    }
    private void numbered(){Channel channel=stage.typed();redrawStage();if(channel!=null)stageAction(new NetworkStage.Act(NetworkStage.Do.PLAY,channel));}
    private void openPlayback(ReceiverClient.Service service){
        Events.add("change to "+service.name());
        // On the multiplex being watched the tuner has nothing to do, so there is nothing to ask the receiver.
        boolean near=shown!=null&&live!=null&&MuxHandoff.same(shown,service.ref());
        Channel channel=networkChannel(service);boolean lean=!compact&&channel!=null,keep=lean&&live!=null&&overlayView!=null;
        if(keep){rest();curtain(service);}else stopPlayback(false);
        int ticket=++playbackTicket;ReceiverClient c=client;playbackPending=true;
        notification="Připravuji stream · "+service.name();
        if(channel!=null)fillVisibleGuide(groupTicket,List.of(channel));
        if(lean){
            // During a tune no catalogue/list flashes: black video plane and the new station's short info only.
            if(!keep){
                playback=new FrameLayout(this);if(service.radio())playback.setBackgroundResource(R.drawable.backdrop);else playback.setBackgroundColor(Color.BLACK);root.addView(playback,new FrameLayout.LayoutParams(MATCH,MATCH));
                overlayView=new NetworkStageView(this,stage,networkLogos);overlayView.setTranslationZ(2);playback.addView(overlayView,new FrameLayout.LayoutParams(MATCH,MATCH));
            }
            stage.play(channel);stage.note("Přepínám stanici…");overlayView.requestFocus();redrawStage();
        }else render();
        ui.postDelayed(()->{if(!closed&&ticket==playbackTicket)preparePlayback(c,service,ticket,near);},0);
    }
    private void preparePlayback(ReceiverClient c,ReceiverClient.Service service,int ticket,boolean near){
        playIo.execute(()->{
            try{
                StreamHandoff.check(()->ticket==playbackTicket);Thread.sleep(180);StreamHandoff.check(()->ticket==playbackTicket);
                if(near){loadStream(c,service,ticket);return;}
                String current=MuxHandoff.current(c.optional("/api/getcurrent"));Events.add("sample current known");
                if(MuxHandoff.different(current,service.ref())){
                    boolean safe=false;
                    for(int i=0;i<18;i++){
                        StreamHandoff.check(()->ticket==playbackTicket);
                        JSONObject status=c.json("/api/statusinfo"),device=c.device(),timers=c.json("/api/timerlist");
                        if(MuxHandoff.idle(device,status,timers,System.currentTimeMillis()/1000)){safe=true;break;}
                        if(i<17)Thread.sleep(200);
                    }
                    if(!safe)throw new IOException("Nelze bezpečně přeladit: tuner je obsazený, chybí údaje nebo čeká nahrávání.");
                    StreamHandoff.check(()->ticket==playbackTicket);
                    String latest=MuxHandoff.current(c.json("/api/getcurrent"));
                    if(!latest.equalsIgnoreCase(current)&&!latest.equalsIgnoreCase(service.ref()))throw new IOException("Jiný klient změnil přijímač. Přeladění zrušeno.");
                    if(MuxHandoff.different(latest,service.ref())){
                        StreamHandoff.check(()->ticket==playbackTicket);Events.add("tuner free");c.zap(service);
                        boolean locked=false;
                        for(int i=0;i<16;i++){
                            StreamHandoff.check(()->ticket==playbackTicket);
                            String actual=MuxHandoff.current(c.optional("/api/getcurrent"));
                            if(actual.equalsIgnoreCase(service.ref())&&MuxHandoff.locked(c.optional("/api/tunersignal"))){locked=true;break;}
                            Thread.sleep(150);
                        }
                        if(!locked)throw new IOException("Přijímač nepotvrdil požadovanou službu a signál multiplexu.");
                        Events.add("tuned");
                    }
                }
                loadStream(c,service,ticket);
            }catch(Exception e){playbackFailure(ticket,e);}
        });
    }
    private void loadStream(ReceiverClient c,ReceiverClient.Service service,int ticket)throws IOException{
        StreamHandoff.check(()->ticket==playbackTicket);URI uri=c.stream(service);
        ui.post(()->{if(!closed&&ticket==playbackTicket){playbackPending=false;startPlayer(c,uri,service,compatiblePreferred);}});
    }
    private void playbackFailure(int ticket,Exception e){ui.post(()->{if(!closed&&ticket==playbackTicket){stopPlayback(true);announce(reason(e));}});}
    private void startPlayer(ReceiverClient c,URI uri,ReceiverClient.Service service,boolean compatible){
        final int ticket=playbackTicket;mediaSignal="";pageAddress=null;notification="";
        Channel channel=networkChannel(service);boolean lean=!compact&&channel!=null;
        try{
            boolean ready=lean&&playback!=null&&overlayView!=null;
            if(!ready){
                if(playback!=null)root.removeView(playback);
                overlayView=null;playback=new FrameLayout(this);playback.setBackgroundColor(Color.BLACK);root.addView(playback,new FrameLayout.LayoutParams(MATCH,MATCH));
            }
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);Refresh.television(this);
            int number=NetworkChannels.number(service.ref(),3);boolean small=!service.name().toUpperCase(Locale.ROOT).contains("HD");
            LivePlayer.Watcher watcher=new LivePlayer.Watcher(){
                private boolean on(){return !closed&&ticket==playbackTicket&&live!=null;}
                @Override public void picture(){if(on())pictured();}
                @Override public void facts(){if(on())updatePlaybackFacts(service);}
                @Override public void page(String url){if(on()&&pageAddress==null){pageAddress=url;Events.add("broadcast page "+url);}}
                @Override public void waiting(){if(on())say("Příjem vypadl, obnovuji ho…");}
                @Override public void lost(boolean decoder,String code){if(on())playerLost(c,uri,service,compatible,decoder,code);}
                @Override public void plain(String why){if(on()){sharpen(SharpPicture.Mode.OFF);say("Vylepšení obrazu se vypnulo: "+why);}}
            };
            if(live!=null)live.change(uri,number,small,watcher);
            else{
                live=new LivePlayer(this,c,uri,number,compatible,small,watcher);live.view.setUseController(!lean);playback.addView(live.view,0,new FrameLayout.LayoutParams(MATCH,MATCH));
                if(lean){curtain=new View(this);curtain(service);playback.addView(curtain,1,new FrameLayout.LayoutParams(MATCH,MATCH));}
                placed=null;place();
            }
            live.described(saved.getBoolean("described",false));
            if(lean&&!service.radio())live.sharp(sharpMode());
            if(lean){
                if(!ready){stage.play(channel);overlayView=new NetworkStageView(this,stage,networkLogos);overlayView.setTranslationZ(2);playback.addView(overlayView,new FrameLayout.LayoutParams(MATCH,MATCH));}
                if(web==null&&channel.kind()==Channel.Kind.TV)ui.post(()->{if(!closed&&ticket==playbackTicket)browser();});
                stage.note("Načítám obraz…");overlayView.requestFocus();redrawStage();
            }else{
                LinearLayout bar=horiz();bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(dp(10),dp(8),dp(10),dp(8));bar.setBackground(box(0xcc0a1220,0,LINE,0));
                Button back=button("◀  Zpět",()->stopPlayback(true));bar.addView(back);bar.addView(label("  "+service.name(),17,INK,true),new LinearLayout.LayoutParams(0,WRAP,1));
                bar.addView(button("Stopy",this::tracksDialog));playback.addView(bar,new FrameLayout.LayoutParams(MATCH,WRAP,Gravity.TOP));back.requestFocus();
            }
            saved.edit().putString(preference("last"),service.ref()).apply();
            if(service.radio()&&lean)ui.postDelayed(()->{if(ticket==playbackTicket&&stage!=null){stage.note("");redrawStage();}},4000);
            refreshPlaybackSignal(c,service,ticket);
        }catch(RuntimeException e){Events.add("player "+e);stopPlayback(true);announce("Přehrávač se nespustil.");}
    }
    /** Between two channels: the player is kept, behind a curtain so that the last picture does not stay standing. */
    private void rest(){
        cancelStageHold();if(playerErrorDialog!=null){playerErrorDialog.dismiss();playerErrorDialog=null;}
        leavePage();playbackTicket++;ui.removeCallbacks(hideOverlay);shown=null;live.rest();
        live.view.setLayoutParams(new FrameLayout.LayoutParams(MATCH,MATCH));live.view.setTranslationZ(0);curtain.setVisibility(View.VISIBLE);
        curtain.setLayoutParams(new FrameLayout.LayoutParams(MATCH,MATCH));playback.setBackgroundColor(Color.BLACK);placed=null;
        if(stage.playing()!=null)stage.stopped();
    }
    private void curtain(ReceiverClient.Service service){if(service.radio())curtain.setBackgroundResource(R.drawable.backdrop);else curtain.setBackgroundColor(Color.BLACK);}
    /** The place in the page the picture was last put to; null for the whole screen. */
    private float[] placed;
    /** Moves the picture where the screen wants it. The player and its surface stay, so nothing stops or starts again. */
    private void place(){
        if(live==null||curtain==null||playback==null||root.getWidth()==0)return;
        float[] to=stage.window();if(to==placed)return;
        placed=to;FrameLayout.LayoutParams at=new FrameLayout.LayoutParams(MATCH,MATCH);
        if(to!=null){float x=root.getWidth()/960f,y=root.getHeight()/540f;at=new FrameLayout.LayoutParams(Math.round(to[2]*x),Math.round(to[3]*y));at.leftMargin=Math.round(to[0]*x);at.topMargin=Math.round(to[1]*y);}
        if(to==null)playback.setBackgroundColor(Color.BLACK);else playback.setBackgroundResource(R.drawable.backdrop);
        live.view.setLayoutParams(at);live.view.setTranslationZ(0);curtain.setLayoutParams(new FrameLayout.LayoutParams(at));
    }
    /** From the whole screen to the pages, the channel plays on in a corner of them. */
    private void shrink(){
        cancelStageHold();ui.removeCallbacks(hideOverlay);String address=pageAddress;leavePage();pageAddress=address;
        page=0;renderStage();Channel focused=stage.focused();if(focused!=null)fillVisibleGuide(groupTicket,List.of(focused));
    }
    private void enlarge(){
        redrawStage();updatePlaybackFacts(stageServices.get(NetworkChannels.ref(stage.playing())));
        ui.removeCallbacks(hideOverlay);ui.postDelayed(hideOverlay,5000);ui.removeCallbacks(openPage);ui.postDelayed(openPage,PAGE_AFTER);
    }
    private void pictured(){
        if(curtain!=null)curtain.setVisibility(View.GONE);
        Channel seen=stage.current();shown=seen==null?null:NetworkChannels.ref(seen);
        Events.add("picture");if(overlayView==null)return;
        stage.note("");redrawStage();ui.removeCallbacks(hideOverlay);ui.postDelayed(hideOverlay,5000);
        ui.removeCallbacks(openPage);if(web==null||!web.open())ui.postDelayed(openPage,PAGE_AFTER);
        else web.presenting(stage.playing());
    }
    private void say(String text){if(overlayView==null)return;stage.note(text);redrawStage();ui.removeCallbacks(hideOverlay);ui.postDelayed(hideOverlay,5000);}
    private void playerLost(ReceiverClient c,URI uri,ReceiverClient.Service service,boolean compatible,boolean decoder,String code){
        AlertDialog.Builder error=new AlertDialog.Builder(this).setTitle("Přehrávání se nezdařilo")
            .setMessage(decoder?"Toto zařízení nedokázalo dekódovat obraz.\n"+code:"Přijímač přestal posílat obraz a nepodařilo se ho obnovit. Možná je vypnutý, nemá signál nebo je tuner obsazený.\n"+service.identity()+"\n"+code)
            .setNegativeButton("Zavřít",(d,w)->stopPlayback(true)).setOnCancelListener(d->stopPlayback(true));
        if(decoder&&!compatible)error.setPositiveButton("Kompatibilní dekodér",(d,w)->{compatiblePreferred=true;stopPlayback(false);startPlayer(c,uri,service,true);});
        else if(!decoder)error.setPositiveButton("Zkusit znovu",(d,w)->openPlayback(service));
        AlertDialog shown=error.create();playerErrorDialog=shown;shown.setOnDismissListener(d->{if(playerErrorDialog==shown)playerErrorDialog=null;});shown.show();
    }

    // The station's page

    /** Once the picture is there, so that the page never slows changing channels down. */
    /** The browser takes seconds to start for the first time, so it starts while the first picture is still being waited for. */
    private boolean browser(){
        if(web==null)try{web=new HbbtvView(this,new Around());web.loadUrl("about:blank");Events.add("browser ready");}catch(RuntimeException none){Events.add("no browser: "+none);return false;}
        return true;
    }
    private void openPage(){
        Channel channel=stage.playing();if(channel==null||live==null||overlayView==null||web!=null&&web.open())return;
        String address=Hbbtv.page(channel);if(address==null&&channel.kind()==Channel.Kind.TV)address=Hbbtv.address(pageAddress);
        if(address==null)return;
        if(!browser())return;
        if(web.getParent() instanceof ViewGroup old)old.removeView(web);
        playback.addView(web,playback.indexOfChild(overlayView),new FrameLayout.LayoutParams(MATCH,MATCH));web.open(channel,address);
        updatePlaybackFacts(stageServices.get(NetworkChannels.ref(channel)));
    }
    /** The channel goes, the browser stays for the next one. */
    private void leavePage(){
        ui.removeCallbacks(openPage);if(web!=null){web.leave();if(web.getParent() instanceof ViewGroup old)old.removeView(web);}
        ui.removeCallbacks(hush);silence=false;inPage=-1;webOk=false;pageAddress=null;
    }
    private void closeWeb(){if(web==null)return;leavePage();web.destroy();web=null;}
    private final class Around implements HbbtvView.Television{
        @Override public void picture(int x,int y,int width,int height){
            if(live==null||playback==null||playback.getWidth()==0||stage.behind()!=null)return;
            boolean whole=x==0&&y==0&&width==1280&&height==720;float scale=playback.getWidth()/1280f;
            FrameLayout.LayoutParams at=new FrameLayout.LayoutParams(whole?MATCH:Math.round(width*scale),whole?MATCH:Math.round(height*scale));
            at.leftMargin=Math.round(x*scale);at.topMargin=Math.round(y*scale);live.view.setLayoutParams(at);
            // A page has its background behind the small picture too, so there the picture has to be on top.
            live.view.setTranslationZ(whole?0:1);
        }
        /** Pages switch this there and back within a moment; only the last word counts. */
        @Override public void suspend(boolean on){silence=on;ui.removeCallbacks(hush);ui.postDelayed(hush,HUSH);}
        @Override public void gone(String why){Events.add(why);picture(0,0,1280,720);closeWeb();suspend(false);}
    }
    private void hush(){if(live!=null)live.silent(silence);}
    /** Remotes without coloured keys: holding OK is the red one. */
    private void pressRed(){
        if(web==null||!web.open()){say("Tahle stanice teď HbbTV nenabízí.");return;}
        if(!web.ready()){say("Stránka stanice se ještě načítá, zkuste to za chvíli.");return;}
        colour(403);
    }
    private void colour(int code){if(web==null||!web.wants(code))return;stage.hideInfo();redrawStage();web.key(true,code);web.key(false,code);}
    /** An open menu takes everything but the volume and the like. */
    private boolean toMenu(KeyEvent event,int code){
        Keys.Key key=Keys.of(code);if(key==null&&Keys.digit(code)<0&&!Keys.session(code))return false;
        Menu menu=stage.menu();Menu.Row chosen=menu.key(key,event.getAction()==KeyEvent.ACTION_DOWN,event.getRepeatCount());
        if(menu.closed())stage.menu(null);if(chosen!=null)chosen.run().run();redrawStage();return true;
    }
    /** What the page asked for goes to it. Channel keys never do, and holding Back always leads out of it. */
    private boolean toPage(KeyEvent event,int key){
        int code=Hbbtv.code(key),repeat=event.getRepeatCount();boolean down=event.getAction()==KeyEvent.ACTION_DOWN;
        if(code==13&&(webOk||down&&repeat==0&&web.wants(13)&&!stage.covering())){
            if(down&&repeat==0){webOk=true;webHeld=false;}
            else if(down&&!webHeld&&event.getEventTime()-event.getDownTime()>=HOLD_OK_MS){webHeld=true;coloursDialog();}
            else if(!down){webOk=false;if(!webHeld&&!event.isCanceled()){web.key(true,13);web.key(false,13);}}
            return true;
        }
        if(!down&&inPage!=key||down&&(stage.covering()||!web.wants(code)))return false;
        inPage=down?key:-1;
        if(code==Hbbtv.BACK&&repeat>0){if(event.isLongPress())web.restart();return true;}
        if(stage.over()==NetworkStage.Over.INFO){stage.hideInfo();redrawStage();}
        web.key(down,code);return true;
    }
    private void colours(List<Menu.Row> rows,String section){
        String[] names={"Červené","Zelené","Žluté","Modré"};
        for(int i=0;i<4;i++){int code=403+i;if(web!=null&&web.wants(code))rows.add(row(section,names[i],"",Menu.Mark.NONE,()->colour(code)));}
    }
    private void coloursDialog(){
        List<Menu.Row> rows=new ArrayList<>();colours(rows,"");
        rows.add(row("","Zpět na kanál","zavře stránku stanice",Menu.Mark.NONE,()->{if(web!=null)web.restart();}));open("Barevná tlačítka","Pro stránku stanice",rows);
    }

    // The picture

    private SharpPicture.Mode sharpMode(){try{return SharpPicture.Mode.valueOf(saved.getString("sharp","OFF"));}catch(IllegalArgumentException odd){return SharpPicture.Mode.OFF;}}
    private void sharpen(SharpPicture.Mode mode){saved.edit().putString("sharp",mode.name()).apply();if(live!=null)live.sharp(mode);}
    private void pictureDialog(){
        String[][] names={{"Vypnuto","obraz tak, jak přišel"},{"Zapnuto","dopočítá kanály 540p na Full HD"},{"Porovnání","vlevo původní, vpravo vylepšený"}};List<Menu.Row> rows=new ArrayList<>();
        for(SharpPicture.Mode mode:SharpPicture.Mode.values())rows.add(row("",names[mode.ordinal()][0],names[mode.ordinal()][1],mark(sharpMode()==mode),()->{sharpen(mode);if(mode!=SharpPicture.Mode.OFF&&live!=null&&live.full())say("Tenhle kanál vysílá ve Full HD, ten zůstává beze změny.");}));
        open("Vylepšení obrazu","",rows);
    }
    private void updatePlaybackFacts(ReceiverClient.Service service){
        if(overlayView==null||stage.playing()==null||live==null||service==null)return;
        String facts=live.facts();boolean page=web!=null&&web.open();
        stage.media(facts.isEmpty()?"Formát zatím neznámý":facts);
        stage.signal(NetworkCatalogue.muxLabel(NetworkCatalogue.mux("enigma:"+service.ref()))+" · "+(mediaSignal.isEmpty()?"Signál neověřen":mediaSignal));
        stage.hbbtv(page?"HbbTV":"",page);redrawStage();
    }
    private void refreshPlaybackSignal(ReceiverClient c,ReceiverClient.Service service,int ticket){
        task(()->{String before=MuxHandoff.current(c.optional("/api/getcurrent"));if(!before.equalsIgnoreCase(service.ref()))return "Signál jiné stanice · neověřen";
            JSONObject signal=c.optional("/api/tunersignal");String after=MuxHandoff.current(c.optional("/api/getcurrent"));return before.equalsIgnoreCase(after)?PlaybackFacts.signal(signal):"Signál neověřen";},
            value->{if(ticket==playbackTicket&&live!=null){mediaSignal=value;updatePlaybackFacts(service);}},e->{});
    }
    private static final int SOUND=androidx.media3.common.C.TRACK_TYPE_AUDIO,TEXT=androidx.media3.common.C.TRACK_TYPE_TEXT;
    private void tracksDialog(){
        if(live==null)return;final androidx.media3.common.Player player=live.player;List<Menu.Row> rows=new ArrayList<>();
        boolean describes=live.describes(),described=live.described();
        if(describes||described)rows.add(row("ZVUK","Popis pro nevidomé",describes?"komentář přes hlavní zvuk":"tenhle pořad ho teď nemá",described?Menu.Mark.ON:Menu.Mark.OFF,()->describe(!described)));
        for(int type:new int[]{SOUND,TEXT}){
            List<androidx.media3.common.TrackSelectionOverride> picks=new ArrayList<>();List<Tracks.Track> facts=new ArrayList<>();List<String> details=new ArrayList<>();List<Boolean> on=new ArrayList<>();
            for(var group:player.getCurrentTracks().getGroups())if(group.getType()==type)for(int i=0;i<group.length;i++){
                var f=group.getTrackFormat(i);
                // The voice alone is of no use to anybody; it is in the first line, mixed.
                if(!group.isTrackSupported(i)||type==SOUND&&live.kind(f)!=TransportAudio.Kind.MAIN&&(describes||!live.standalone(f)))continue;
                picks.add(new androidx.media3.common.TrackSelectionOverride(group.getMediaTrackGroup(),i));on.add(group.isTrackSelected(i));
                facts.add(new Tracks.Track(f.language==null?"":f.language,0,type==SOUND&&live.kind(f)!=TransportAudio.Kind.MAIN,(f.roleFlags&androidx.media3.common.C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND)!=0,false,f.label==null?"":f.label));
                String speakers=f.channelCount==1?"mono":f.channelCount==2?"stereo":f.channelCount==6?"5.1":f.channelCount>0?f.channelCount+" kanálů":"";
                details.add(type==TEXT?"":PlaybackFacts.codec(f.sampleMimeType).replace("E-AC-3","Dolby Digital Plus").replace("AC-3","Dolby Digital")+(speakers.isEmpty()?"":" · "+speakers));
            }
            if(picks.isEmpty())continue;
            if(type==TEXT)rows.add(row("TITULKY","Bez titulků","",mark(!on.contains(true)),()->{if(live!=null)player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(TEXT,true).build());}));
            List<String> names=Tracks.names(facts,new Tracks.Words(type==SOUND?"Zvuk %1$d":"Titulky %1$d","Původní znění","Více jazyků","popis pro nevidomé","pro neslyšící"),new Locale("cs","CZ"));
            for(int i=0;i<picks.size();i++){var pick=picks.get(i);String[] name=names.get(i).split(", ",2);String more=name.length>1?name[1]:"";
                rows.add(row(type==SOUND?"ZVUK":"TITULKY",name[0],more+(more.isEmpty()||details.get(i).isEmpty()?"":" · ")+details.get(i),mark(on.get(i)),()->{
                    if(live==null)return;if(type==SOUND)describe(false);
                    player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(type,false).setOverrideForType(pick).build());}));}
        }
        rows.add(row("OBRAZ","Vylepšení obrazu",switch(sharpMode()){case OFF->"Vypnuto";case ON->"Zapnuto";default->"Porovnání";},Menu.Mark.NONE,this::pictureDialog));
        colours(rows,"TLAČÍTKA HBBTV");
        open("Zvuk, titulky a obraz",stage.playing()==null?"":stage.playing().name(),rows);
    }
    /** Kept for the next channels too: who needs it needs it everywhere. */
    private void describe(boolean on){saved.edit().putBoolean("described",on).apply();if(live!=null)live.described(on);}
    private void stopPlayback(boolean rerender){
        cancelStageHold();if(playerErrorDialog!=null){playerErrorDialog.dismiss();playerErrorDialog=null;}
        leavePage();playbackPending=false;playbackTicket++;ui.removeCallbacks(hideOverlay);
        if(stage!=null){if(stage.playing()!=null)stage.stopped();stage.quiet();}overlayView=null;placed=null;
        shown=null;if(live!=null){live.release();live=null;curtain=null;}
        if(playback!=null){root.removeView(playback);playback=null;}
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);if(rerender)render();
    }
}

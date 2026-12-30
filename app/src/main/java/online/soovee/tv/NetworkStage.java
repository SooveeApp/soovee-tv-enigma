package online.soovee.tv;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Everything on the screen: channels, guide and radios, and over the picture the side list
 * and the information panel. Knows nothing of Android; answers a key with what the activity should do.
 */
final class NetworkStage {
    enum Page { CHANNELS, GUIDE, RADIOS, SETTINGS }

    enum Area { TABS, FILTER, ROWS }
    enum View { ALL, FAVOURITES, MULTIPLEXES }

    enum Over { NONE, INFO, LIST }

    enum Do { NOTHING, PLAY, MENU, TRACKS, BROWSE, EXIT, MANAGE, ORDER, VIEW_CHANGED, HBBTV, ARRANGED, MOVED }

    /** Which list is being put in order. */
    enum Rows { MAIN, FAVOURITES, RADIOS, MULTIPLEX }

    record Act(Do what, Channel channel) { }

    private static final int WHITE = 0xFFFFFFFF, SOFT = 0xB8FFFFFF, ACCENT = 0xFF5CC8FF, PANEL = 0xD90F1A2C, EDGE = 0x2EFFFFFF;
    private static final float ROW = 55, FIRST = 112, SEEN = 385, MINUTE_WIDE = 760 / 150f, GUIDE_LEFT = 150, GUIDE_ROW = 40;
    static final long MINUTE = 60_000, HALF = 30 * MINUTE, AHEAD = 7 * 24 * 60 * MINUTE;
    private static final int GUIDE_ROWS = 5, SIDE_ROWS = 6;
    private static final Act NOTHING = new Act(Do.NOTHING, null);

    private final Words words;
    private final DateTimeFormatter clock;
    private final ZoneId zone;
    private final Lines lines = new Lines();
    /** What plays on in the small window while somebody looks for something else. */
    private Channel behind;
    /** The guide was opened from the picture, so Back leads to it. */
    private boolean returning;
    /** Or from the list of channels, with the arrow. */
    private boolean aside;
    private About about;
    private static final float[] BESIDE = {560, 70, 360, 202.5f}, ABOVE = {580, 70, 338, 190}, ASIDE = {955, 535, 4, 4};
    /** Where the small picture belongs, null when nothing plays there. The pages without a place for it keep it in a corner. */
    float[] window() {
        if (behind == null) return null;
        return page == Page.SETTINGS || arranging != null ? ASIDE : page == Page.GUIDE ? ABOVE : BESIDE;
    }
    Channel behind() { return behind; }
    /** Playing, large or small. */
    Channel current() { return playing != null ? playing : behind; }
    /** The one in the small window was chosen: true, and it is the large one again. */
    boolean back(Channel channel) {
        if (behind == null || !behind.key().equals(channel.key())) return false;
        playing = behind;
        behind = null;
        returning = false;
        about = null;
        menu = null;
        over = Over.INFO;
        return true;
    }
    void quiet() { behind = null; returning = false; }
    About about() { return about; }
    /** Something of ours takes the arrows and OK, so a station's page must not. */
    boolean covering() { return over == Over.LIST || about != null; }
    private Act tell(Channel channel, long time) {
        if (channel == null) return NOTHING;
        about = new About(channel, guide(channel), time, zone);
        if (over == Over.INFO) over = Over.NONE;
        return NOTHING;
    }
    /** From the menu of a channel, for remotes without the key; in the guide about the programme somebody stands on. */
    void tell(Channel channel) {
        tell(channel, playing == null && page == Page.GUIDE ? time : System.currentTimeMillis());
    }
    private Act shrink() {
        Channel channel = playing;
        stopped();
        behind = channel;
        returning = page == Page.GUIDE;
        aside = false;
        return new Act(Do.BROWSE, channel);
    }
    private List<Channel> tv = Collections.emptyList(), radios = Collections.emptyList(), favourites = Collections.emptyList(), catalogue=Collections.emptyList();
    private Map<String, List<Programme>> guides = Collections.emptyMap();

    private Page page = Page.CHANNELS;
    private Area area = Area.ROWS;
    private int row, side, filter, muxRow;
    private View view=View.ALL;
    private String muxId="",media="",signal="",hbbtv="";
    private Regions regions=Regions.NONE;
    void regions(Regions now){regions=now;}
    Channel byKey(String key){for(Channel c:catalogue)if(c.key().equals(key))return c;return null;}
    private boolean hbbReady,holdCue,paged;
    /** The radio's page is in front of the radio's screen. */
    void paged(boolean on){paged=on;}
    boolean hbbHoldAvailable(){return playing!=null&&!covering()&&hbbReady;}
    void hbbHoldCue(boolean visible){holdCue=visible&&hbbHoldAvailable();}
    void hbbtv(String status,boolean ready){hbbtv=status;hbbReady=ready;}
    private List<NetworkCatalogue.Mux> multiplexes=Collections.emptyList();
    private String sort=Say.it("původní", "original");
    View view(){return view;}
    String muxId(){return muxId;}
    void selection(View v,String id){view=v;filter=v.ordinal();muxId=id==null?"":id;row=0;area=Area.ROWS;aim();}
    void sort(String name){sort=name;}
    void media(String facts){media=facts;}
    void signal(String facts){signal=facts;}
    private boolean loaded;
    private View sideView=View.ALL;
    private String sideMux="";
    private int sideMuxRow;
    private long time, from;
    private float scroll, drawn;
    private Over over = Over.NONE;
    private Channel playing;
    private String note = "", typed = "", source = "", bouquet = "", status = "";
    void badge(String model,String group,String message){source=model;bouquet=group;status=message;}
    void browse(boolean program){page=program?Page.GUIDE:Page.CHANNELS;area=Area.ROWS;if(program)aimGuide(System.currentTimeMillis());aim();}
    void homeTab(){page=Page.SETTINGS;area=Area.ROWS;}
    private Menu menu;
    private Arranging arranging;
    /** The shown list while one channel is carried through it. */
    private List<Channel> lifted;
    private int liftedFrom;
    private boolean put;
    void arrange(Arranging cards){arranging=cards;}
    Arranging arranging(){return arranging;}
    /** Neither the numbers nor a station's page may take the keys now. */
    boolean busy(){return arranging!=null||lifted!=null;}
    List<Channel> lifted(){return lifted;}
    int liftedFrom(){return liftedFrom;}
    int liftedAt(){return playing==null?row:side;}
    Rows listed(){
        if(playing==null?page==Page.RADIOS:playing.kind()==Channel.Kind.RADIO)return Rows.RADIOS;
        View shown=playing!=null?sideView:page==Page.CHANNELS?view:View.ALL;
        return shown==View.FAVOURITES?Rows.FAVOURITES:shown==View.MULTIPLEXES?Rows.MULTIPLEX:Rows.MAIN;
    }
    /** To the list that was put in order, from its beginning. */
    private void list(Rows which){
        View wanted=which==Rows.FAVOURITES?View.FAVOURITES:View.ALL;
        if(playing!=null){sideView=wanted;sideMux="";side=0;over=Over.LIST;return;}
        page=which==Rows.RADIOS?Page.RADIOS:Page.CHANNELS;
        if(which!=Rows.RADIOS){view=wanted;filter=view.ordinal();muxId="";}
        row=0;drawn=0;area=Area.ROWS;aim();
    }
    /** The channel comes off its place in the list on the screen and goes with the arrows until OK. */
    void lift(Channel channel){
        if(playing==null&&page==Page.GUIDE){page=Page.CHANNELS;view=View.ALL;filter=0;drawn=0;}
        List<Channel> list=playing==null?rows():sideRows();int from=Channel.find(list,channel.key());
        if(from<0)return;
        lifted=new java.util.ArrayList<>(list);liftedFrom=from;
        if(playing==null){row=from;area=Area.ROWS;aim();}else{side=from;over=Over.LIST;}
    }
    private void carry(int to){
        int from=liftedAt();to=Math.max(0,Math.min(to,lifted.size()-1));
        lifted.add(to,lifted.remove(from));
        if(playing==null){row=to;aim();}else side=to;
    }
    private Act carrying(Keys.Key key){
        switch(key){
            case UP: carry(liftedAt()-1);break;
            case DOWN: carry(liftedAt()+1);break;
            case LEFT: case NEXT: carry(liftedAt()-5);break;
            case RIGHT: case PREVIOUS: carry(liftedAt()+5);break;
            case OK:
                if(!typed.isEmpty())typed();
                if(liftedAt()==liftedFrom){lifted=null;return NOTHING;}
                // The list stays as it is on the screen until the new order has come.
                put=true;return new Act(Do.MOVED,lifted.get(liftedAt()));
            case BACK: carry(liftedFrom);lifted=null;typed="";break;
            default:break;
        }
        return NOTHING;
    }
    /** What plays or played last, and what before it. */
    private Channel watched,before;
    private List<Menu.Row> settings=Collections.emptyList();
    private String health="";
    private int column,cell;
    Menu menu(){return menu;}
    void menu(Menu open){menu=open;}
    void settings(List<Menu.Row> rows,String state){settings=rows;health=state;}
    boolean isSettingsTab(){return playing==null&&page==Page.SETTINGS;}
    boolean radiosOpen(){return playing==null&&page==Page.RADIOS;}
    List<Channel> radios(){return radios;}
    Channel focused(){List<Channel> list=playing!=null&&over==Over.LIST?sideRows():rows();int at=playing!=null&&over==Over.LIST?side:row;return at>=0&&at<list.size()?list.get(at):null;}

    NetworkStage(Words words, ZoneId zone) {
        this.words = words;
        this.zone = zone;
        clock = DateTimeFormatter.ofPattern("HH:mm").withZone(zone);
    }

    // What there is to show

    /** After every reading: the selection stays on its channel wherever a scan has moved it. */
    void channels(List<Channel> all, List<String> chosen) {
        String selected = key(rows(), row), listed = key(sideRows(), side);
        tv=NetworkCatalogue.mainTV(all,regions);
        catalogue=new java.util.ArrayList<>(NetworkCatalogue.numberedViews(all,regions));
        int radio=0;
        for(int i=0;i<catalogue.size();i++)if(catalogue.get(i).kind()==Channel.Kind.RADIO)catalogue.set(i,catalogue.get(i).as(Integer.toString(++radio),catalogue.get(i).name()));
        if(put){lifted=null;put=false;}
        radios=Channel.of(catalogue,Channel.Kind.RADIO);
        favourites=Favourites.of(Channel.of(catalogue,Channel.Kind.TV),chosen==null?Collections.emptyList():chosen);
        multiplexes=NetworkCatalogue.multiplexes(catalogue);
        if(!muxId.isEmpty()&&multiplexes.stream().noneMatch(m->m.id().equals(muxId)))muxId="";
        muxRow=Math.max(0,Math.min(muxRow,multiplexes.size()-1));
        row = place(rows(), selected, row);
        if(!sideMux.isEmpty()&&multiplexes.stream().noneMatch(m->m.id().equals(sideMux)))sideMux="";
        sideMuxRow=Math.max(0,Math.min(sideMuxRow,multiplexes.size()-1));
        side = place(sideRows(), listed, side);
        loaded = true;
        if (playing != null) {
            Channel c=byKey(playing.key());
            if(c!=null)playing=c;
        }
        if(behind!=null&&byKey(behind.key())!=null)behind=byKey(behind.key());
        aim();
    }

    void guides(Map<String, List<Programme>> read) {
        guides = read;
    }

    private static String key(List<Channel> list, int at) {
        return at >= 0 && at < list.size() ? list.get(at).key() : null;
    }

    private static int place(List<Channel> list, String key, int old) {
        int at = key == null ? -1 : Channel.find(list, key);
        return at >= 0 ? at : Math.max(0, Math.min(old, list.size() - 1));
    }

    private List<Channel> rows() {
        if(lifted!=null&&playing==null)return lifted;
        if(page==Page.RADIOS)return radios;
        if(page!=Page.CHANNELS||view==View.ALL)return tv;
        if(view==View.FAVOURITES)return favourites;
        for(var m:multiplexes)if(m.id().equals(muxId))return m.stations();
        return Collections.emptyList();
    }

    private List<Channel> sideRows() {
        if(lifted!=null&&playing!=null)return lifted;
        if (playing != null && playing.kind() == Channel.Kind.RADIO) return radios;
        if(sideView==View.ALL)return tv;
        if(sideView==View.FAVOURITES)return favourites;
        for(var m:multiplexes)if(m.id().equals(sideMux))return m.stations();
        return Collections.emptyList();
    }

    private List<Programme> guide(Channel channel) {
        return guides.getOrDefault(channel.key(), Collections.emptyList());
    }

    // Watching

    Channel playing() {
        return playing;
    }

    Over over() {
        return over;
    }

    void play(Channel channel) {
        Channel canonical=byKey(channel.key());menu=null;arranging=null;lifted=null;put=false;
        if(watched!=null&&!watched.key().equals(channel.key()))before=watched;watched=channel;
        playing=canonical==null?channel:canonical;behind=null;returning=false;about=null;
        note = "";media="";signal="";hbbtv="";hbbReady=false;holdCue=false;
        over = Over.INFO;
    }

    /** Back to the page the channel belongs to, standing on it. */
    void stopped() {
        if (playing == null) return;
        menu=null;lifted=null;put=false;about=null;
        if (page != Page.GUIDE) {
            page = playing.kind() == Channel.Kind.RADIO ? Page.RADIOS : Page.CHANNELS;
            area = Area.ROWS;
        }
        row = place(rows(), playing.key(), row);
        playing = null;
        holdCue=false;
        over = Over.NONE;
        typed = "";
        aim();
        drawn = scroll;
    }

    void note(String text) {
        note = text;
        if (over == Over.NONE && playing != null) over = Over.INFO;
    }

    void hideInfo() {
        if (behind != null) note = "";
        if (over == Over.INFO && playing != null && playing.kind() != Channel.Kind.RADIO) over = Over.NONE;
    }

    /** The channel after the playing one among its own kind, or null. */
    Channel step(int by) {
        List<Channel> list = playing != null && playing.kind() == Channel.Kind.RADIO ? radios : page==Page.CHANNELS&&!rows().isEmpty()&&Channel.find(rows(),playing==null?"":playing.key())>=0?rows():tv;
        int at = Channel.step(playing == null ? -1 : Channel.find(list, playing.key()), by, list.size());
        return at < 0 ? null : list.get(at);
    }

    void digit(int digit) {
        if (arranging != null) return;
        typed = typed.length() >= 3 ? String.valueOf(digit) : typed + digit;
    }

    /** The channel with the typed number, or null; the number is spent either way. */
    Channel typed() {
        String number = typed.replaceFirst("^0+(?=.)", "");
        typed = "";
        if (number.isEmpty()) return null;
        if (lifted != null) {
            carry(Integer.parseInt(number) - 1);
            return null;
        }
        // Radios have numbers of their own, for whoever is among them.
        boolean radio = playing == null ? page == Page.RADIOS : playing.kind() == Channel.Kind.RADIO;
        for (List<Channel> list : radio ? List.of(radios, tv) : List.of(tv, radios)) for (Channel channel : list) if (channel.number().equals(number)) return channel;
        return null;
    }

    // Keys

    Act key(Keys.Key key, long now) {
        if (arranging != null) {
            if (key == Keys.Key.BACK && !arranging.held()) {
                // The numbers are kept as they are given; the list they made comes next.
                Arranging cards = arranging;
                arranging = null;
                if (!cards.touched()) return NOTHING;
                list(cards.rows());
                return new Act(Do.VIEW_CHANGED, null);
            }
            if (key == Keys.Key.MENU) key = Keys.Key.HOLD;
            if (arranging.key(key)) return new Act(Do.ARRANGED, null);
            return NOTHING;
        }
        if (lifted != null) return carrying(key);
        if (about != null) {
            boolean taken = about.key(key);
            if (about.closed()) about = null;
            if (taken) return NOTHING;
        }
        if (playing == null) return page == Page.GUIDE && area == Area.ROWS ? inGuide(key, now) : onPage(key, now);
        return over == Over.LIST ? inList(key, now) : watching(key, now);
    }

    private Act watching(Keys.Key key, long now) {
        switch (key) {
            case UP: case NEXT: return tune(step(1));
            case DOWN: case PREVIOUS: return tune(step(-1));
            case HOLD: if(!hbbReady)over=Over.INFO;return new Act(Do.HBBTV,playing);
            case OK:
                if (over == Over.NONE) { over = Over.INFO; return NOTHING; }
                over = Over.LIST;
                sideView=view==View.FAVOURITES&&Channel.find(favourites,playing.key())>=0?View.FAVOURITES:view==View.MULTIPLEXES&&!muxId.isEmpty()&&Channel.find(rows(),playing.key())>=0?View.MULTIPLEXES:View.ALL;
                sideMux=sideView==View.MULTIPLEXES?muxId:"";sideMuxRow=0;
                side = place(sideRows(), playing.key(), 0);
                return NOTHING;
            case LEFT: case INFO: return tell(playing, now);
            case RIGHT:
                if (over == Over.INFO) return new Act(Do.TRACKS, playing);
                over = Over.INFO;
                return NOTHING;
            case TRACKS: case MENU: return new Act(Do.TRACKS, playing);
            case LAST: return tune(before);
            case GUIDE:
                page = Page.GUIDE;
                area = Area.ROWS;
                aimGuide(now);
                return shrink();
            case BACK:
                if (over == Over.INFO && playing.kind() != Channel.Kind.RADIO) {
                    over = Over.NONE;
                    return NOTHING;
                }
                return shrink();
            default:
                hideInfo();
                return NOTHING;
        }
    }

    private boolean sideMuxList(){return playing.kind()!=Channel.Kind.RADIO&&sideView==View.MULTIPLEXES&&sideMux.isEmpty();}
    private Act inList(Keys.Key key, long now) {
        List<Channel> list=sideRows();
        switch(key){
            case NEXT: over=Over.INFO;return tune(step(1));
            case PREVIOUS: over=Over.INFO;return tune(step(-1));
            case LEFT: case RIGHT:
                if(playing.kind()==Channel.Kind.RADIO)break;
                String selected=key(list,side);
                sideView=View.values()[Math.floorMod(sideView.ordinal()+(key==Keys.Key.RIGHT?1:-1),View.values().length)];
                sideMux="";sideMuxRow=0;side=place(sideRows(),selected==null?playing.key():selected,0);
                break;
            case UP: if(sideMuxList())sideMuxRow=Math.max(0,sideMuxRow-1);else if(!list.isEmpty())side=Channel.step(side,-1,list.size());break;
            case DOWN: if(sideMuxList())sideMuxRow=Math.min(Math.max(0,multiplexes.size()-1),sideMuxRow+1);else if(!list.isEmpty())side=Channel.step(side,1,list.size());break;
            case OK:
                if(sideMuxList()){
                    if(sideMuxRow<multiplexes.size()){sideMux=multiplexes.get(sideMuxRow).id();side=place(sideRows(),playing.key(),0);}
                    break;
                }
                if(key(list,side)==null)break;
                if(list.get(side).key().equals(playing.key()))over=Over.NONE;
                else {over=Over.INFO;return tune(list.get(side));}
                break;
            case INFO: return sideMuxList()||key(list,side)==null?NOTHING:tell(list.get(side),now);
            case HOLD: case MENU: return sideMuxList()?NOTHING:at(Do.MENU,list,side);
            case BACK:
                if(sideView==View.MULTIPLEXES&&!sideMux.isEmpty()&&playing.kind()!=Channel.Kind.RADIO){sideMux="";break;}
                over=Over.NONE;break;
            default:over=Over.NONE;
        }
        return NOTHING;
    }

    private Act onPage(Keys.Key key,long now) {
        List<Channel> list=rows();
        boolean muxPage=page==Page.CHANNELS&&view==View.MULTIPLEXES&&muxId.isEmpty();
        if(key==Keys.Key.GUIDE){aside=false;page=Page.GUIDE;area=Area.ROWS;aimGuide(now);return NOTHING;}
        if(key==Keys.Key.LAST)return tune(watched);
        if(key==Keys.Key.MENU){if(page==Page.SETTINGS)return NOTHING;return new Act(Do.MANAGE,null);}
        if(page==Page.SETTINGS&&area==Area.ROWS&&key!=Keys.Key.BACK)return inSettings(key);
        if(key==Keys.Key.BACK){
            if(page==Page.SETTINGS){page=Page.CHANNELS;area=Area.ROWS;row=0;aim();return NOTHING;}
            if(area==Area.TABS)return new Act(Do.EXIT,null);
            if(page==Page.CHANNELS&&view==View.MULTIPLEXES&&!muxId.isEmpty()&&area==Area.ROWS){muxId="";row=0;aim();return new Act(Do.VIEW_CHANGED,null);}
            area=area==Area.ROWS&&page==Page.CHANNELS?Area.FILTER:Area.TABS;aim();return NOTHING;
        }
        if(area==Area.TABS){
            if(key==Keys.Key.LEFT||key==Keys.Key.RIGHT){
                int next=page.ordinal()+(key==Keys.Key.RIGHT?1:-1);if(next<0||next>=Page.values().length)return NOTHING;
                page=Page.values()[next];row=0;drawn=0;returning=false;aside=false;if(behind!=null&&page!=Page.SETTINGS)row=place(rows(),behind.key(),0);if(page==Page.GUIDE)aimGuide(now);
            }else if(key==Keys.Key.DOWN||key==Keys.Key.OK){
                area=page==Page.CHANNELS?Area.FILTER:Area.ROWS;
            }
        }else if(area==Area.FILTER){
            if(key==Keys.Key.LEFT)filter=Math.max(0,filter-1);
            else if(key==Keys.Key.RIGHT)filter=Math.min(3,filter+1);
            else if(key==Keys.Key.UP)area=Area.TABS;
            else if(key==Keys.Key.OK){
                if(filter==3)return new Act(Do.ORDER,null);
                view=View.values()[filter];muxId="";row=0;muxRow=0;area=Area.ROWS;aim();return new Act(Do.VIEW_CHANGED,null);
            }else if(key==Keys.Key.DOWN)area=Area.ROWS;
        }else if(muxPage){
            if(key==Keys.Key.UP){if(muxRow==0)area=Area.FILTER;else muxRow--;}
            else if(key==Keys.Key.DOWN)muxRow=Math.min(Math.max(0,multiplexes.size()-1),muxRow+1);
            else if(key==Keys.Key.OK&&muxRow<multiplexes.size()){muxId=multiplexes.get(muxRow).id();row=0;aim();return new Act(Do.VIEW_CHANGED,null);}
        }else if(key==Keys.Key.RIGHT&&page==Page.CHANNELS&&row<list.size()){
            Channel on=list.get(row);page=Page.GUIDE;aimGuide(now);row=place(tv,on.key(),0);returning=false;aside=true;
        }else if(key==Keys.Key.LEFT||key==Keys.Key.INFO)return row<list.size()?tell(list.get(row),now):NOTHING;
        else if(key==Keys.Key.OK)return at(Do.PLAY,list,row);
        else if(key==Keys.Key.HOLD)return at(Do.MENU,list,row);
        else if(key==Keys.Key.UP&&row==0)area=page==Page.CHANNELS?Area.FILTER:Area.TABS;
        else if(key==Keys.Key.UP)row--;
        else if(key==Keys.Key.DOWN)row=Math.max(0,Math.min(list.size()-1,row+1));
        else if(key==Keys.Key.NEXT)row=Math.max(0,row-5);
        else if(key==Keys.Key.PREVIOUS)row=Math.max(0,Math.min(list.size()-1,row+5));
        aim();return NOTHING;
    }

    private Act inGuide(Keys.Key key, long now) {
        if (tv.isEmpty()) return onPage(Keys.Key.BACK, now);
        Programme cell = Programme.cell(guide(tv.get(row)), time);
        switch (key) {
            case LEFT:
                // Without a programme by the hour, so a channel nobody knows about can be crossed too.
                time = Math.max(now, cell.title().isEmpty() ? Math.max(cell.start() - 1, time - 2 * HALF) : cell.start() - 1);
                break;
            case RIGHT:
                time = Math.min(now + AHEAD, cell.title().isEmpty() ? Math.min(cell.end(), time + 2 * HALF) : cell.end());
                break;
            case UP:
                if (row == 0) area = Area.TABS;
                else row--;
                break;
            case DOWN: row = Math.min(tv.size() - 1, row + 1); break;
            case NEXT: time = Math.min(now + AHEAD, time + 48 * HALF); break;
            case PREVIOUS: time = Math.max(now, time - 48 * HALF); break;
            case OK: return cell.start() > now && !cell.title().isEmpty() ? tell(tv.get(row), time) : at(Do.PLAY, tv, row);
            case INFO: return tell(tv.get(row), time);
            case HOLD: return at(Do.MENU, tv, row);
            case MENU: return new Act(Do.MANAGE, null);
            // The same key leads back to the picture it was opened from.
            case GUIDE: case LAST: return tune(watched);
            case BACK:
                if (returning && behind != null) return new Act(Do.PLAY, behind);
                if (aside) {
                    Channel on = tv.get(row);
                    page = Page.CHANNELS;
                    aside = false;
                    row = place(rows(), on.key(), 0);
                    aim();
                    drawn = scroll;
                    return NOTHING;
                }
                area = Area.TABS;
                break;
            default: break;
        }
        while (time >= from + 4 * HALF) from += HALF;
        while (time < from) from -= HALF;
        return NOTHING;
    }

    private void aimGuide(long now) {
        time = now;
        from = now - Math.floorMod(now, HALF);
        row = playing == null ? Math.min(row, Math.max(0, tv.size() - 1)) : place(tv, playing.key(), 0);
    }

    private static Act tune(Channel channel) {
        return channel == null ? NOTHING : new Act(Do.PLAY, channel);
    }

    private static Act at(Do what, List<Channel> list, int at) {
        return at < 0 || at >= list.size() ? NOTHING : new Act(what, list.get(at));
    }

    // Drawing

    private void aim() {
        if (area != Area.ROWS) { scroll = 0; return; }
        // The neighbours stay in sight on both sides.
        float top = ROW * row, most = Math.max(0, ROW * rows().size() - SEEN);
        scroll = Math.max(0, Math.min(most, Math.max(top + 2 * ROW - SEEN, Math.min(scroll, top - ROW))));
    }

    /** One step of the scrolling; true while there is more. */
    boolean move() {
        drawn += (scroll - drawn) * .4f;
        if (Math.abs(scroll - drawn) < .5f) drawn = scroll;
        return drawn != scroll;
    }

    void draw(Paper p, long now) {
        if (arranging != null) {
            arranging.draw(p);
        } else if (playing == null) {
            if (page == Page.GUIDE) guide(p, now);
            else if(page==Page.SETTINGS)settings(p);
            else page(p, now);
            top(p, now);
        } else {
            boolean radio = playing.kind() == Channel.Kind.RADIO;
            if (radio && over == Over.LIST && menu == null && about == null) Tile.draw(p, playing.name(), playing.key(), 535, 150, 240, 130, 40);
            else if (radio && (!paged || menu != null || about != null)) radio(p, now);
            if (radio && over != Over.LIST) { }
            else if (menu != null || about != null) p.scrim(0, 270, 960, 270);
            else if (over == Over.INFO) info(p, now);
            else if (over == Over.LIST) list(p, now);
            if(menu==null&&holdCue&&hbbHoldAvailable())drawHoldCue(p);
        }
        if (window() == ASIDE) p.box(950, 530, 10, 10, 0, 0xFF19142F, 0, 0);
        if (about != null) about.draw(p, now);
        if (menu != null) menu.draw(p);
        if (!typed.isEmpty()) {
            p.box(800, 30, 130, 66, 20, PANEL, EDGE, 1);
            p.text(typed, 865 - p.width(typed, 36, 700) / 2, 76, 36, 700, WHITE, 0);
        }
    }

    private void drawHoldCue(Paper p){
        float x=648,y=28,w=272;
        p.box(x,y,w,64,10,0xF3111727,0x90FFFFFF,1);
        p.box(x+13,y+13,12,12,6,0xFFF13F4B,0,0);
        p.text(Say.it("HbbTV · dlouhý stisk ✓", "HbbTV · long press ✓"),x+33,y+24,14,850,WHITE,w-42);
        p.text(Say.it("Uvolněte OK, otevře se nabídka stanice.", "Let OK go to open the station's page."),x+13,y+44,11,650,SUB,w-26);
        p.box(x+13,y+53,w-26,3,1.5f,0xFFF13F4B,0,0);
    }

    private void top(Paper p, long now) {
        p.text("soovee", 40, 43, 17, 800, 0xFFD4DFE8, 0);
        p.text("TV", 42 + p.width("soovee", 17, 800), 43, 17, 800, SKY, 0);
        float x = 170;
        String[] names = {words.channels(), words.guide(), words.radios(), Say.it("Nastavení", "Settings")};
        for (int i = 0; i < names.length; i++) {
            boolean on = page.ordinal() == i, focus = on && area == Area.TABS;
            float w = p.width(names[i], 14, on ? 800 : 600);
            if (focus) p.box(x - 12, 23, w + 24, 31, 8, 0xD91B3444, SKY, 1.5f);
            p.text(names[i], x, 43, 14, on ? 800 : 600, on ? WHITE : SUB, 0);
            if (on && !focus) p.box(x, 52, w, 2.5f, 1, SKY, 0, 0);
            x += w + 28;
        }
        String time = at(now);
        float right = 920 - p.width(time, 19, 800);
        p.text(time, right, 43, 19, 800, WHITE, 0);
        if (!status.isEmpty()) {
            float w = Math.min(p.width(status, 10.5f, 600), right - 20 - x);
            p.text(status, right - 20 - w, 42, 10.5f, 600, SUB, w + 1);
        }
    }

    private static void panel(Paper p, float x, float y, float w, float h) {
        p.box(x, y, w, h, 12, 0xF20B111B, 0x38A8C0D4, .7f);
    }

    /** The same mark of the selection as in the menu at the side. */
    private static void selected(Paper p, float x, float y, float w, float h) {
        p.box(x, y, w, h, 0, 0xD91B3444, 0x5C77D6E8, 1);
        p.box(x, y, 2.5f, h, 0, SKY, 0, 0);
    }

    /** The frame of the small picture, or the sign of the channel somebody stands on when nothing plays. */
    private void picture(Paper p, float[] at, Channel focused, long now) {
        if (behind == null) {
            panel(p, at[0], at[1], at[2], at[3]);
            if (focused != null) Tile.draw(p, focused.name(), focused.key(), at[0] + at[2] / 2 - 80, at[1] + at[3] / 2 - 43, 160, 86, 28);
            return;
        }
        if (behind.kind() == Channel.Kind.RADIO) {
            panel(p, at[0], at[1], at[2], at[3]);
            Tile.draw(p, behind.name(), behind.key(), at[0] + at[2] / 2 - 80, at[1] + at[3] / 2 - 38, 160, 86, 28);
        }
        p.box(at[0] - 1, at[1] - 1, at[2] + 2, at[3] + 2, 2, 0, 0x5C77D6E8, 1);
        String text = note.isEmpty() ? Say.it("HRAJE  ·  ", "PLAYING  ·  ") + behind.name() : note;
        float w = Math.min(at[2] - 24, p.width(text, 9.5f, 750) + 46);
        p.box(at[0] + 12, at[1] + 12, w, 20, 10, 0xC8050A12, 0, 0);
        p.box(at[0] + 22, at[1] + 19, 6, 6, 3, SKY, 0, 0);
        p.text(text, at[0] + 34, at[1] + 25.5f, 9.5f, 750, WHITE, w - 42);
        Programme on = Programme.now(guide(behind), now);
        if (on == null) return;
        float base = at[1] + at[3];
        p.box(at[0], base - 34, at[2], 34, 0, 0xC8050A12, 0, 0);
        p.text(on.title(), at[0] + 12, base - 14, 12.5f, 750, WHITE, at[2] - 24);
        thinProgress(p, at[0] + 12, base - 7, at[2] - 24, on.progress(now), 2);
    }

    // Settings: everything about the picture, the channels and where they come from on one page, with what is set now

    private static final float CARD_WIDE = 285, CARD_TALL = 58;

    /** A section each; what is over three goes under the shortest of them. */
    private List<List<Menu.Row>> columns() {
        java.util.Map<String, List<Menu.Row>> sections = new java.util.LinkedHashMap<>();
        for (Menu.Row row : settings) sections.computeIfAbsent(row.section(), name -> new java.util.ArrayList<>()).add(row);
        List<List<Menu.Row>> columns = new java.util.ArrayList<>();
        for (List<Menu.Row> section : sections.values()) {
            if (columns.size() < 3) columns.add(section);
            else java.util.Collections.min(columns, java.util.Comparator.comparingInt(List::size)).addAll(section);
        }
        return columns;
    }

    private Act inSettings(Keys.Key key) {
        List<List<Menu.Row>> columns = columns();
        if (columns.isEmpty()) return NOTHING;
        column = Math.min(column, columns.size() - 1);
        cell = Math.min(cell, columns.get(column).size() - 1);
        switch (key) {
            case UP: if (cell == 0) area = Area.TABS; else cell--; break;
            case DOWN: cell = Math.min(cell + 1, columns.get(column).size() - 1); break;
            case LEFT: column = Math.max(0, column - 1); break;
            case RIGHT: column = Math.min(columns.size() - 1, column + 1); break;
            case OK: columns.get(column).get(cell).run().run(); break;
            default: break;
        }
        cell = Math.min(cell, columns.get(column).size() - 1);
        return NOTHING;
    }

    private void settings(Paper p) {
        List<List<Menu.Row>> columns = columns();
        for (int c = 0; c < columns.size(); c++) {
            float x = 40 + c * (CARD_WIDE + 12.5f), y = 112;
            for (int i = 0; i < columns.get(c).size(); i++, y += CARD_TALL + 8) {
                Menu.Row row = columns.get(c).get(i);
                boolean first = i == 0 || !row.section().equals(columns.get(c).get(i - 1).section());
                if (first && i > 0) y += 25;
                if (first) p.text(row.section(), x + 2, y - 13, 11, 800, SKY, CARD_WIDE);
                boolean focus = area == Area.ROWS && c == column && i == cell;
                glass(p, x, y, CARD_WIDE, CARD_TALL, 14, focus, 0x12FFFFFF);
                float wide = CARD_WIDE - (row.mark() == Menu.Mark.NONE ? 32 : 72);
                p.text(row.title(), x + 16, y + 25, 15, 650, WHITE, wide);
                p.text(row.detail(), x + 16, y + 43, 11, 550, focus ? 0xFFD4DFE8 : SUB, wide);
                Menu.mark(p, row.mark(), x + CARD_WIDE - 16, y + CARD_TALL / 2);
            }
        }
        p.box(40, 459, 880, 46, 14, 0x12FFFFFF, 0x14FFFFFF, 1);
        p.box(58, 478, 8, 8, 4, 0xFF81E5B2, 0, 0);
        p.text(source, 76, 487, 14, 700, WHITE, 180);
        p.text(health, 270, 487, 12, 550, SOFT, 632);
        p.text(Say.it("OK otevřít nebo přepnout  ·  Zpět na kanály", "OK open or switch  ·  Back to channels"), 40, 526, 11, 500, SOFT, 880);
    }

    private void page(Paper p, long now) {
        List<Channel> list = rows();
        boolean channels = page == Page.CHANNELS, muxPage = channels && view == View.MULTIPLEXES && muxId.isEmpty();
        panel(p, 40, 70, 500, 436);
        float x = 60;
        if (channels) {
            String[] tabs = {Say.it("Všechny ", "All ") + tv.size(), Say.it("Oblíbené ", "Favourites ") + favourites.size(), view == View.MULTIPLEXES && !muxId.isEmpty() ? NetworkCatalogue.muxLabel(muxId).split(" · ")[0] : Say.it("Multiplexy", "Multiplexes"), Say.it("Řazení", "Order")};
            for (int i = 0; i < tabs.length; i++) {
                boolean on = i == view.ordinal(), focus = area == Area.FILTER && filter == i;
                float w = p.width(tabs[i], 11.5f, 750);
                if (focus) p.box(x - 9, 78, w + 18, 24, 6, 0xD91B3444, SKY, 1.5f);
                p.text(tabs[i], x, 94, 11.5f, 750, on || focus ? WHITE : SUB, 0);
                if (on) p.box(x, 104, w, 2, 0, SKY, 0, 0);
                x += w + 26;
            }
            p.text(sort, 520 - p.width(sort, 10, 600), 94, 10, 600, SUB, 0);
        } else p.text(Say.it("Živá rádia  ·  ", "Live radios  ·  ") + radios.size(), x, 94, 11.5f, 750, WHITE, 0);
        p.box(60, 106, 460, .5f, 0, LINE, 0, 0);

        Channel focused = muxPage ? null : row < list.size() ? list.get(row) : null;
        picture(p, BESIDE, focused, now);
        if (muxPage) {
            if (multiplexes.isEmpty()) p.text(Say.it("Multiplexy stanic nejsou známé.", "The multiplexes are not known."), 60, 145, 14, 600, WHITE, 460);
            int start = Math.max(0, Math.min(muxRow - 3, multiplexes.size() - 7));
            for (int i = start; i < Math.min(multiplexes.size(), start + 7); i++) {
                NetworkCatalogue.Mux mux = multiplexes.get(i);
                float y = FIRST + (i - start) * ROW;
                if (area == Area.ROWS && muxRow == i) selected(p, 40, y, 500, ROW - 1);
                p.text(mux.label().split(" · ")[0], 60, y + 23, 14, 750, WHITE, 440);
                p.text(mux.stations().size() + Say.it(" stanic", " stations"), 60, y + 40, 10.5f, 600, SUB, 440);
            }
            hint(p, Say.it("↑ ↓ multiplex  ·  OK otevřít  ·  Zpět volby seznamu", "↑ ↓ multiplex  ·  OK open  ·  Back to options"));
            return;
        }
        if (list.isEmpty()) {
            boolean own = channels && view == View.FAVOURITES;
            p.text(own ? Say.it("Zatím žádné oblíbené stanice.", "No favourite stations yet.") : loaded ? Say.it("Žádné stanice v tomto seznamu.", "No stations in this list.") : words.loading(), 60, 145, 15, 750, WHITE, 460);
            if (own) lines.draw(p, Say.it("Ve Všech podržte na stanici OK a přidejte si vlastní oblíbené.", "Hold OK on a station under All to add it."), 60, 168, 11.5f, 460, 0, 2, SUB);
            hint(p, Say.it("↑ volby seznamu  ·  ← → výběr  ·  OK potvrdit", "↑ options  ·  ← → choose  ·  OK confirm"));
            return;
        }
        p.clip(40, FIRST - 1, 500, SEEN + 2);
        for (int i = 0; i < list.size(); i++) {
            float y = FIRST + ROW * i - drawn;
            if (y + ROW < FIRST || y > FIRST + SEEN) continue;
            boolean focus = i == row && (area == Area.ROWS || lifted != null);
            row(p, lifted == null ? list.get(i) : list.get(i).as(Integer.toString(i + 1), list.get(i).name()), y, focus, now);
            if (lifted != null && focus) held(p, 42, y, 496, ROW - 1, 0);
        }
        p.unclip();
        float all = ROW * list.size();
        if (all > SEEN) {
            float tall = Math.max(40, SEEN * SEEN / all);
            p.box(533, FIRST + (SEEN - tall) * Math.min(1, drawn / (all - SEEN)), 3, tall, 1.5f, 0x80FFFFFF, 0, 0);
        }
        details(p, focused, now);
        hint(p, lifted != null ? Say.it("↑ ↓ posouvat  ·  ← → o pět  ·  číslo na dané místo  ·  OK položit  ·  Zpět vrátit", "↑ ↓ move  ·  ← → by five  ·  number for a place  ·  OK put down  ·  Back undo")
                : Say.it("OK přehrát  ·  ← o pořadu  ·  ", "OK play  ·  ← about  ·  ") + (channels ? Say.it("→ program  ·  ", "→ guide  ·  ") : "") + Say.it("podržet OK upravit", "hold OK to edit") + (channels ? Say.it("  ·  ↑ volby seznamu", "  ·  ↑ options") : ""));
    }

    private static void hint(Paper p, String keys) {
        p.text(keys, 40, 526, 10.5f, 600, SUB, 880);
    }

    private void row(Paper p, Channel channel, float y, boolean focus, long now) {
        if (focus) selected(p, 40, y, 500, ROW - 1);
        else p.box(60, y + ROW - .5f, 460, .5f, 0, 0x30536572, 0, 0);
        Channel plays = current();
        String n = stationNumber(channel);
        p.text(n, 78 - p.width(n, 13, 750), y + 32, 13, 750, focus ? WHITE : SUB, 0);
        Tile.draw(p, channel.name(), channel.key(), 90, y + 9, 66, 36, 12);
        Programme on = Programme.now(guide(channel), now);
        boolean live = plays != null && plays.key().equals(channel.key());
        if (live) p.box(168, y + 32, 6, 6, 3, SKY, 0, 0);
        float from = live ? 180 : 168;
        p.text(channel.name(), from, y + 39, 10.5f, 600, live ? SKY : focus ? 0xFFD4DFE8 : SUB, 175);
        String mux = NetworkCatalogue.muxName(channel);
        if (!mux.isEmpty()) p.text("·  " + mux, from + Math.min(175, p.width(channel.name(), 10.5f, 600)) + 6, y + 39, 10.5f, 600, SUB, 80);
        if (on == null) {
            p.text(words.noProgramme(), 168, y + 23, 13, 600, SUB, 250);
            return;
        }
        p.text(on.title(), 168, y + 23, 14, 750, WHITE, 262);
        if (lifted != null && focus) return;
        String span = span(on);
        p.text(span, 520 - p.width(span, 11, 600), y + 23, 11, 600, SUB, 0);
        thinProgress(p, 440, y + 35, 80, on.progress(now), 3);
    }

    /** Under the small picture: what the channel somebody stands on has now. */
    private void details(Paper p, Channel channel, long now) {
        if (channel == null) return;
        List<Programme> guide = guide(channel);
        Programme on = Programme.now(guide, now), next = Programme.next(guide, now);
        String mux = NetworkCatalogue.muxName(channel);
        p.text(Say.it("PRÁVĚ NA ", "NOW ON ") + channel.name().toUpperCase(java.util.Locale.ROOT) + (mux.isEmpty() ? "" : "  ·  " + mux), 562, 300, 9.5f, 800, SKY, 356);
        p.text(on == null ? words.noProgramme() : on.title(), 562, 326, on == null ? 15 : 20, 800, on == null ? SUB : WHITE, 358);
        if (on != null) {
            timing(p, on, 562, 346, 358, now);
            if (on.text().isEmpty()) About.facts(p, on, 562, 360, 920);
            else lines.draw(p, on.text(), 562, 370, 11.5f, 356, 0, 4, 0xFFD4DFE8);
        }
        if (next == null) return;
        p.box(562, 444, 358, .5f, 0, LINE, 0, 0);
        p.text(Say.it("POTOM", "NEXT"), 562, 463, 9.5f, 800, SKY, 0);
        p.text(at(next.start()), 562, 485, 12, 700, SUB, 0);
        p.text(next.title(), 606, 485, 13, 750, WHITE, 312);
    }

    /** A radio has no picture, so its screen says what the picture would. */
    private void radio(Paper p, long now) {
        p.text("soovee", 48, 47, 15, 800, 0xFFD3DCE4, 0);
        p.text("TV", 50 + p.width("soovee", 15, 800), 47, 15, 800, SKY, 0);
        String time = at(now);
        p.text(time, 912 - p.width(time, 16.5f, 850), 52, 16.5f, 850, WHITE, 0);
        panel(p, 48, 90, 250, 250);
        Tile.draw(p, playing.name(), playing.key(), 68, 140, 210, 150, 38);
        List<Programme> guide = guide(playing);
        Programme on = Programme.now(guide, now), next = Programme.next(guide, now);
        p.text(playing.name(), 330, 112, 17, 800, WHITE, 582);
        String mux = NetworkCatalogue.mux(playing);
        p.text(Say.it("rádio ", "radio ") + stationNumber(playing) + (mux.isEmpty() ? "" : "  ·  " + NetworkCatalogue.muxLabel(mux).split(" · ")[0]) + (note.isEmpty() ? "" : "  ·  " + note), 330, 131, 11, 600, note.isEmpty() ? SUB : SKY, 582);
        p.text(Say.it("PRÁVĚ VYSÍLÁ", "ON NOW"), 330, 170, 9.5f, 800, SKY, 0);
        p.text(on == null ? words.noProgramme() : on.title(), 330, 202, on == null ? 20 : 27, 800, WHITE, 582);
        if (on != null) {
            timing(p, on, 330, 227, 582, now);
            lines.draw(p, on.text(), 330, 254, 12.5f, 580, 0, 4, 0xFFD4DFE8);
        }
        if (next != null) {
            p.text(Say.it("POTOM", "NEXT"), 330, 338, 9.5f, 800, SKY, 0);
            p.text(at(next.start()) + "  ·  " + next.title(), 380, 338, 12.5f, 700, WHITE, 532);
        }
        panel(p, 48, 376, 864, 112);
        p.text(Say.it("RÁDIA", "RADIOS"), 68, 397, 9.5f, 800, SKY, 0);
        int at = Channel.find(radios, playing.key()), first = Math.max(0, Math.min(at - 3, radios.size() - 7));
        for (int i = first; i < Math.min(radios.size(), first + 7); i++) {
            Channel one = radios.get(i);
            float x = 68 + (i - first) * 119;
            if (i == at) p.box(x - 5, 405, 120, 75, 10, 0xFF1B3444, SKY, 2);
            Tile.draw(p, one.name(), one.key(), x, 410, 110, 46, 14);
            float w = Math.min(108, p.width(one.name(), 9.5f, 650));
            p.text(one.name(), x + 55 - w / 2, 471, 9.5f, 650, i == at ? WHITE : SUB, 109);
        }
        p.text(Say.it("↑ ↓ nebo CH ± další rádio  ·  ← o pořadu  ·  OK seznam rádií  ·  Zpět do seznamu", "↑ ↓ or CH ± another radio  ·  ← about  ·  OK list of radios  ·  Back to the list") + (hbbReady ? Say.it("  ·  podrž OK · HbbTV", "  ·  hold OK · HbbTV") : ""), 48, 512, 10.5f, 600, SUB, 864);
    }

    private static final int SKY=0xFF72D6EC, SUB=0xFFADC0CD, LINE=0x60536572;
    private void playbackTop(Paper p,long now,boolean brand){
        // Narrow, subtle high-contrast backing for busy video; no permanently visible chrome.
        p.topScrim(0,0,960,95);
        if(brand){p.text("soovee",48,47,15,800,0xFFD3DCE4,0);p.text("TV",50+p.width("soovee",15,800),47,15,800,SKY,0);}
        String t=at(now);p.text(t,912-p.width(t,16.5f,850),52,16.5f,850,WHITE,0);
    }
    private static String stationNumber(Channel c){
        if(c.number().isEmpty())return "REG";
        try{return String.format(java.util.Locale.ROOT,"%02d",Integer.parseInt(c.number()));}catch(NumberFormatException e){return c.number();}
    }
    private void drawerRow(Paper p,float y,Channel c,boolean focus,long now){
        if(focus){p.box(28,y,327.5f,56,0,0xD91B3444,0x5C77D6E8,1);p.box(28,y,2.5f,56,0,SKY,0,0);}
        p.box(28,y+55.5f,327.5f,.5f,0,0x503B4D5C,0,0);
        String n=stationNumber(c);p.text(n,70-p.width(n,12.5f,800),y+33,12.5f,800,focus?SKY:SUB,0);
        Tile.draw(p,c.name(),c.key(),78.5f,y+14,47,29,10);
        Programme on=Programme.now(guide(c),now);
        String mux=NetworkCatalogue.muxName(c);p.text(c.name()+(mux.isEmpty()?"":"  ·  "+mux),133.5f,y+20,10,650,focus?SKY:SUB,210);
        p.text(on==null?words.noProgramme():on.title(),133.5f,y+37,13,800,WHITE,210);
        if(on!=null)thinProgress(p,133.5f,y+45,160,on.progress(now),1.5f);
    }
    private void thinProgress(Paper p,float x,float y,float w,int percent,float thickness){
        if(w<=0)return;p.box(x,y,w,thickness,1,0xFF62717C,0,0);
        if(percent>0)p.box(x,y,Math.max(1,w*percent/100f),thickness,1,SKY,0,0);
    }
    private void timing(Paper p,Programme on,float x,float y,float width,long now){
        if(on==null)return;String start=at(on.start()),end=at(on.end());
        float sw=p.width(start,11.5f,700),ew=p.width(end,11.5f,700);
        p.text(start,x,y,11.5f,700,WHITE,0);p.text(end,x+width-ew,y,11.5f,700,WHITE,0);
        thinProgress(p,x+sw+9,y-6,width-sw-ew-18,on.progress(now),3);
    }
    private String duration(Programme p){
        long minutes=Math.max(0,(p.end()-p.start())/MINUTE);return minutes>0?minutes+" min":"";
    }
    private void list(Paper p,long now){
        p.scrim(0,270,960,270);playbackTop(p,now,false);
        p.box(28,29,327.5f,482,12,0xEA0B111B,0x38A8C0D4,.7f);
        boolean radio=playing.kind()==Channel.Kind.RADIO;
        p.text(radio?words.radios():words.channels(),48,72,22.5f,850,WHITE,288);
        String count=radio?radios.size()+Say.it(" rádií", " radios"):tv.size()+Say.it(" TV služeb", " channels");
        p.text(count+" · "+source+(!sideMux.isEmpty()&&!radio?" · "+NetworkCatalogue.muxLabel(sideMux).split(" · ")[0]:""),48,94,10.5f,600,SUB,287);
        if(!radio){
            String[] tabs={Say.it("Všechny", "All"),Say.it("Oblíbené", "Favourites"),Say.it("Multiplexy", "Multiplexes")};float x=48;
            for(int i=0;i<tabs.length;i++){
                float w=p.width(tabs[i],11.5f,750);boolean selected=sideView.ordinal()==i;
                p.text(tabs[i],x,124,11.5f,750,selected?WHITE:SUB,0);
                if(selected)p.box(x,134.5f,w,2,0,SKY,0,0);x+=w+14;
            }
        }else p.text(Say.it("Živé rádio", "Live radio"),48,124,11.5f,750,SKY,280);
        p.box(48,136.5f,287.5f,.5f,0,LINE,0,0);
        if(sideMuxList()){
            int first=Math.max(0,Math.min(sideMuxRow-2,multiplexes.size()-SIDE_ROWS));
            for(int i=first;i<Math.min(multiplexes.size(),first+SIDE_ROWS);i++){
                var m=multiplexes.get(i);float y=145+(i-first)*56;boolean focus=i==sideMuxRow;
                if(focus){p.box(28,y,327.5f,56,0,0xD91B3444,0x5C77D6E8,1);p.box(28,y,2.5f,56,0,SKY,0,0);}
                p.text(m.label(),48,y+23,14,800,focus?WHITE:SUB,288);
                p.text(m.stations().size()+Say.it(" služeb · OK otevřít", " services · OK open"),48,y+42,11,600,SUB,288);
                p.box(28,y+55.5f,327.5f,.5f,0,LINE,0,0);
            }
            if(multiplexes.isEmpty())p.text(Say.it("Žádné multiplexy", "No multiplexes"),48,167,13,700,WHITE,280);
        }else{
            List<Channel> list=sideRows();
            int first=Math.max(0,Math.min(side-SIDE_ROWS/2+1,list.size()-SIDE_ROWS));
            for(int i=first;i<Math.min(list.size(),first+SIDE_ROWS);i++){
                if(lifted==null)drawerRow(p,145+56*(i-first),list.get(i),i==side,now);
                else {drawerRow(p,145+56*(i-first),list.get(i).as(Integer.toString(i+1),list.get(i).name()),i==side,now);if(i==side)held(p,30,145+56*(i-first),323,55,0);}
            }
            if(list.isEmpty()){p.text(Say.it("Zatím žádné stanice", "No stations yet"),48,167,13,700,WHITE,280);p.text(sideView==View.FAVOURITES?Say.it("Ve Všech stanicích podržte OK a přidejte oblíbené.", "Hold OK on a station under All to add it."):Say.it("← → změnit seznam", "← → change the list"),48,186,11,600,SUB,280);}
        }
        String foot=lifted!=null?Say.it("↑ ↓ posouvat · OK položit · Zpět vrátit", "↑ ↓ move · OK put down · Back undo"):sideMuxList()?Say.it("OK otevřít · ← → seznam", "OK open · ← → list"):!sideMux.isEmpty()?NetworkCatalogue.muxLabel(sideMux)+Say.it(" · Zpět – multiplexy", " · Back – multiplexes"):Say.it("OK přehrát · podrž OK upravit · ← → seznam", "OK play · hold OK to edit · ← → list");
        p.text(foot,47,496,10,650,SUB,296);
        // Keep the live station (not the browsed highlight) as the source for this panel.
        p.box(395,389.5f,517,.5f,0,0x608DA1AA,0,0);
        Programme on=Programme.now(guide(playing),now),next=Programme.next(guide(playing),now);
        p.text(playing.name()+" · "+stationNumber(playing)+Say.it("  /  PRÁVĚ VYSÍLÁME", "  /  ON NOW"),395,418,10,800,0xFFE7F2F7,517);
        p.text(on==null?words.noProgramme():on.title(),395,446,21.5f,800,WHITE,517);
        timing(p,on,395,472,460,now);
        String later=next==null?Say.it("Následující pořad není k dispozici", "Nothing known about what follows"):Say.it("Potom ", "Next ")+at(next.start())+" · "+next.title();
        p.text(later,395,499,11.5f,650,0xFFD4DFE8,402);
        p.box(809.5f,485,41,20,3.5f,0x0905090D,0x90AEBAC3,.5f);
        p.text(Say.it("ZPĚT", "BACK"),815,499,11,850,WHITE,0);p.text(!radio&&!sideMux.isEmpty()?Say.it("Multiplexy", "Multiplexes"):Say.it("Živý obraz", "Picture"),857,499,10.5f,750,WHITE,55);
    }
    private void info(Paper p,long now){
        p.scrim(0,270,960,270);playbackTop(p,now,true);
        Programme on=Programme.now(guide(playing),now),next=Programme.next(guide(playing),now);
        Tile.draw(p,playing.name(),playing.key(),48,414,57.5f,38,13);
        p.text(stationNumber(playing),116,432,19,850,WHITE,58);
        String clean=playing.name().replaceFirst(" HD$","");
        if(p.width(clean,9.5f,650)<=58)p.text(clean,116,448,9.5f,650,SUB,58);
        else{List<String> lines=Tile.lines(clean);if(lines.size()==2){p.text(lines.get(0),116,445,9,650,SUB,58);p.text(lines.get(1),116,456,9,650,SUB,58);}else p.text(clean,116,448,8.5f,650,SUB,58);}
        p.box(177.5f,404,.5f,57.5f,0,LINE,0,0);
        p.text(Say.it("PRÁVĚ VYSÍLÁME", "ON NOW"),201,401,11,850,SKY,430);
        p.text(on==null?words.noProgramme():on.title(),201,432,23.5f,800,WHITE,430);
        timing(p,on,201,458,429,now);
        p.box(652.5f,399.5f,.5f,62,0,LINE,0,0);
        p.text(next==null?Say.it("NÁSLEDUJE", "NEXT"):Say.it("NÁSLEDUJE · ", "NEXT · ")+at(next.start()),667.5f,411,11,850,SUB,245);
        p.text(next==null?words.noProgramme():next.title(),667.5f,436,17.5f,800,WHITE,245);
        if(next!=null)p.text(duration(next),667.5f,457,11,600,SUB,245);
        if(!note.isEmpty())p.text(note,201,475,10,700,SKY,429);
        p.box(48,478,864,.5f,0,0x60AEBAC3,0,0);
        // Raw selected-format facts only. Secondary line keeps tuner identity and BER even when the main row is long.
        String shown=media.isEmpty()?Say.it("Formát zatím neznámý", "Format not known yet"):media.replace("HEVC / H.265","HEVC").replace("H.264 / AVC","H.264").replace(Say.it("fps neznámé", "fps unknown"),"fps —").replace("  |  ","  ·  ").replace("×"," × ");
        String mux="",snr="";
        for(String fact:signal.split(" · ")){if(fact.startsWith("MUX ")||fact.startsWith("Multiplex "))mux=fact;if(fact.startsWith("SNR "))snr=fact;}
        String summary=shown+(snr.isEmpty()?"":"  ·  "+snr)+(mux.isEmpty()?"":"  ·  "+mux);
        float metaSize=p.width(summary,11.5f,650)>565?10.5f:11.5f;
        p.text(summary,48,501,metaSize,650,0xFFD4DFE8,565);
        p.text(signal.isEmpty()?Say.it("Signál neověřen", "Signal not checked"):signal,48,518,9.5f,600,SUB,565);
        float ax=637;
        if(hbbReady){p.box(ax,493,7.5f,7.5f,4,0xFFF13F4B,0,0);p.text("HbbTV",ax+12,501,11,800,WHITE,0);ax+=68;}
        else {p.text("HbbTV —",ax,501,10,600,SUB,63);ax+=68;}
        p.box(ax,487,28,20,3.5f,0x0905090D,0x90AEBAC3,.5f);
        p.text("OK",ax+6,501,11,850,WHITE,0);p.text(words.channels(),ax+32,501,11,750,WHITE,53);
        p.text(Say.it("› Zvuk / titulky", "› Sound / subs"),833,501,11,750,WHITE,79);
        p.text(hbbReady?Say.it("← O pořadu  /  podrž OK · HbbTV  /  CH ±", "← About  /  hold OK · HbbTV  /  CH ±"):Say.it("← O pořadu  /  CH ± nebo ↑ ↓ přepnout", "← About  /  CH ± or ↑ ↓ to change"),637,518,9.5f,600,SUB,275);
    }

    private void guide(Paper p, long now) {
        if (tv.isEmpty()) {
            p.text(loaded ? Say.it("Žádné stanice v tomto seznamu.", "No stations in this list.") : words.loading(), 60, 145, 15, 750, WHITE, 460);
            return;
        }
        Channel focused = tv.get(row);
        Programme cell = Programme.cell(guide(focused), Math.max(time, now));
        boolean known = !cell.title().isEmpty();
        panel(p, 40, 70, 520, 190);
        String day = About.day(known ? cell.start() : time, now, zone);
        p.text((focused.name() + "  ·  " + (day.isEmpty() ? Say.it("dnes", "today") : day) + (known ? " " + span(cell) : "")).toUpperCase(java.util.Locale.ROOT), 60, 95, 9.5f, 800, SKY, 480);
        p.text(known ? cell.title() : words.noProgramme(), 60, 122, 21, 800, WHITE, 480);
        if (known) {
            About.facts(p, cell, 60, 132, 540);
            lines.draw(p, cell.text(), 60, 172, 11.5f, 480, 0, 4, 0xFFD4DFE8);
            boolean running = cell.start() <= now;
            p.text(running ? Say.it("OK pustit", "OK play") + (cell.text().isEmpty() ? "" : Say.it("  ·  podržet OK celý popis", "  ·  hold OK for all of it")) : Say.it("OK celý popis a další pořady", "OK all of it and what follows"), 60, 248, 10, 650, SUB, 480);
        }
        picture(p, ABOVE, focused, now);
        panel(p, 40, 272, 880, 234);
        p.clip(40, 273, 879, 232);
        for (int i = 0; i < 5; i++) p.text(at(from + i * HALF), GUIDE_LEFT + i * 30 * MINUTE_WIDE, 292, 11, 700, SUB, 0);
        p.box(40, 300, 880, .5f, 0, LINE, 0, 0);
        int first = Math.max(0, Math.min(row - GUIDE_ROWS / 2, tv.size() - GUIDE_ROWS));
        long until = from + 150 * MINUTE;
        for (int i = first; i < Math.min(tv.size(), first + GUIDE_ROWS); i++) {
            float y = 304 + GUIDE_ROW * (i - first);
            Channel channel = tv.get(i);
            Tile.draw(p, channel.name(), channel.key(), 56, y + 3, 76, 33, 11);
            List<Programme> guide = guide(channel);
            for (long t = from; t < until; ) {
                Programme c = Programme.cell(guide, t);
                float x = GUIDE_LEFT + wide(Math.max(from, c.start()) - from), end = GUIDE_LEFT + wide(Math.min(until, c.end()) - from);
                boolean focus = area == Area.ROWS && i == row && c.start() <= time && time < c.end(), empty = c.title().isEmpty();
                p.box(x, y + 2, Math.max(3, end - x - 5), 35, 7, focus ? 0xFF1B3444 : empty ? 0x08FFFFFF : c.start() <= now && now < c.end() ? 0x24FFFFFF : 0x12FFFFFF, focus ? SKY : 0x18FFFFFF, focus ? 2 : 1);
                if (end - x > 44) p.text(empty ? words.noProgramme() : c.title(), x + 10, y + 24, 12, focus ? 800 : 600, empty ? 0x66FFFFFF : focus ? WHITE : 0xFFD4DFE8, Math.min(end, 916) - x - 24);
                t = c.end();
            }
        }
        if (now >= from && now < until) p.box(GUIDE_LEFT + wide(now - from), 298, 1.5f, GUIDE_ROW * GUIDE_ROWS + 6, 1, 0x9072D6EC, 0, 0);
        p.unclip();
        hint(p, Say.it("← → čas  ·  ↑ ↓ stanice  ·  OK pustit nebo podrobnosti  ·  CH ± den  ·  ", "← → time  ·  ↑ ↓ station  ·  OK play or details  ·  CH ± day  ·  ") + (returning ? Say.it("Zpět k obrazu", "Back to the picture") : aside ? Say.it("Zpět na kanály", "Back to channels") : Say.it("Zpět záložky", "Back to the tabs")));
    }

    private static float wide(long millis) {
        return millis * MINUTE_WIDE / MINUTE;
    }

    private static void glass(Paper p, float x, float y, float w, float h, float round, boolean focus, int fill) {
        if (focus) p.box(x, y, w, h, round, 0x38FFFFFF, WHITE, 2);
        else p.box(x, y, w, h, round, fill, 0x14FFFFFF, 1);
    }

    /** The carried channel: a coloured edge and the two arrows it goes by. */
    private static void held(Paper p,float x,float y,float w,float h,float round){
        p.box(x,y,w,h,round,0x3072D6EC,SKY,2);
        p.box(x+w-44,y+h/2-12,34,24,12,SKY,0,0);
        p.text("↑↓",x+w-27-p.width("↑↓",14,800)/2,y+h/2+5,14,800,0xFF07101A,0);
    }

    private String at(long time) {
        return clock.format(Instant.ofEpochMilli(time));
    }

    private String span(Programme p) {
        return at(p.start()) + "–" + at(p.end());
    }
}

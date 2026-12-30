package online.soovee.tv;

/** What the screens are drawn on, in units of a 960 × 540 screen. The TV has one, the preview on the Mac another. */
interface Paper {
    void box(float x, float y, float w, float h, float round, int fill, int edge, float thick);

    /** A box fading from the colour to a thinner one, for channel tiles. */
    void shade(float x, float y, float w, float h, float round, int color);

    /** Transparent-to-dark vertical video scrim. Native video renderer supplies the smooth gradient. */
    default void scrim(float x,float y,float w,float h){box(x,y+h*.53f,w,h*.47f,0,0xD405090D,0,0);}

    default void topScrim(float x,float y,float w,float h){box(x,y,w,h,0,0x5005090D,0,0);}

    /** Left-aligned on the baseline; cut with an ellipsis at max unless that is 0. */
    void text(String text, float x, float baseline, float size, int weight, int color, float max);

    /** The channel's logo from the app: how many times wider than tall, 0 when there is none. */
    float logo(String name);

    /** What the logo lies on; most are made for white. */
    default int ground(String name) { return 0xFFFFFFFF; }

    /** Draws that logo exactly there. */
    void picture(String name, float x, float y, float w, float h);

    float width(String text, float size, int weight);

    void clip(float x, float y, float w, float h);

    void unclip();
}

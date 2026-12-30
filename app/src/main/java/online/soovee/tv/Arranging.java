package online.soovee.tv;

import java.util.ArrayList;
import java.util.List;

/**
 * All channels of one list as cards: OK gives the next number, OK again takes it away. What has no number stays behind
 * in the order it had. The cards keep their places meanwhile, so that nobody has to look for them again. Holding OK lays
 * them out as they are ordered now and picks one up; the arrows carry it among the others.
 */
final class Arranging {
    static final int ACROSS = 7, DOWN = 4;
    private static final int WHITE = 0xFFFFFFFF, SUB = 0xFFADC0CD, SKY = 0xFF72D6EC, DARK = 0xFF07101A;
    private static final float WIDE = 118, TALL = 90, GAP = 9, TOP = 106;

    private final String title;
    private final NetworkStage.Rows rows;
    private final List<Channel> cards, numbered = new ArrayList<>();
    private int at, top;
    /** Where the card in the hand was, or -1. */
    private int from = -1;
    private boolean moved;

    /** The numbered ones have their numbers from the last time, wherever their cards are now. */
    Arranging(String title, NetworkStage.Rows rows, List<Channel> cards, List<Channel> already) {
        this.title = title;
        this.rows = rows;
        this.cards = new ArrayList<>(cards);
        for (Channel one : already) {
            int i = Channel.find(cards, one.key());
            if (i >= 0) numbered.add(cards.get(i));
        }
        while (at < cards.size() - 1 && numbered.contains(cards.get(at))) at++;
        if (!cards.isEmpty() && numbered.contains(cards.get(at))) at = 0;
        aim();
    }

    NetworkStage.Rows rows() {
        return rows;
    }

    /** The card somebody stands on. */
    Channel focused() {
        return at < cards.size() ? cards.get(at) : null;
    }

    List<Channel> numbered() {
        return numbered;
    }

    boolean held() {
        return from >= 0;
    }

    /** Whether there is anything to show for it. */
    boolean touched() {
        return moved || !numbered.isEmpty();
    }

    private void lift() {
        Channel card = cards.get(at);
        List<Channel> order = order();
        cards.clear();
        cards.addAll(order);
        from = at = cards.indexOf(card);
    }

    private void carry(int to) {
        to = Math.max(0, Math.min(to, cards.size() - 1));
        cards.add(to, cards.remove(at));
        at = to;
    }

    /** Numbers go by the place; the card in the hand has one when it is among those that have. */
    private int numbers() {
        int count = numbered.size();
        if (from < count) count--;
        return at <= count && count < cards.size() && (from < numbered.size() || at < count) ? count + 1 : count;
    }

    private boolean put() {
        boolean changed = at != from;
        if (changed) {
            int count = numbers();
            numbered.clear();
            numbered.addAll(cards.subList(0, count));
            moved = true;
        }
        from = -1;
        return changed;
    }

    /** True when the order has changed. */
    private boolean carrying(Keys.Key key) {
        switch (key) {
            case LEFT: carry(at - 1); break;
            case RIGHT: carry(at + 1); break;
            case UP: if (at >= ACROSS) carry(at - ACROSS); break;
            case DOWN: if (at / ACROSS < (cards.size() - 1) / ACROSS) carry(at + ACROSS); break;
            case OK: return put();
            case BACK:
                carry(from);
                from = -1;
                break;
            default: break;
        }
        aim();
        return false;
    }

    /** The whole list as it is now wanted. */
    List<Channel> order() {
        List<Channel> order = new ArrayList<>(numbered);
        for (Channel channel : cards) if (!numbered.contains(channel)) order.add(channel);
        return order;
    }

    /** True when the order has changed. */
    boolean key(Keys.Key key) {
        int last = cards.size() - 1;
        if (last < 0) return false;
        if (held()) return carrying(key);
        switch (key) {
            case HOLD: lift(); break;
            case LEFT: at = Math.max(0, at - 1); break;
            case RIGHT: at = Math.min(last, at + 1); break;
            case UP: if (at >= ACROSS) at -= ACROSS; break;
            // From a full row to a shorter last one as well.
            case DOWN: if (at / ACROSS < last / ACROSS) at = Math.min(last, at + ACROSS); break;
            case OK:
                if (!numbered.remove(cards.get(at))) numbered.add(cards.get(at));
                return true;
            default: break;
        }
        aim();
        return false;
    }

    private void aim() {
        int row = at / ACROSS;
        top = Math.max(row - DOWN + 1, Math.min(top, row));
    }

    void draw(Paper p) {
        p.box(0, 0, 960, 540, 0, 0xFA0A1322, 0, 0);
        p.text(title, 40, 52, 24, 800, WHITE, 640);
        p.text(held() ? Say.it("Šipkami ji posuňte na její místo, ostatní se odsunou.", "Move it to its place with the arrows, the others make way.") : Say.it("Dávejte OK v pořadí, v jakém kanály chcete. Zbytek zůstane za nimi.", "Press OK in the order you want the channels. The rest stay behind them."), 40, 76, 12.5f, 550, SUB, 700);
        String count = numbered.size() + " z " + cards.size();
        p.text(count, 920 - p.width(count, 20, 700), 52, 20, 700, SKY, 0);
        for (int i = top * ACROSS; i < Math.min(cards.size(), (top + DOWN) * ACROSS); i++) {
            Channel channel = cards.get(i);
            float x = 40 + i % ACROSS * (WIDE + GAP), y = TOP + (i / ACROSS - top) * (TALL + GAP);
            int number = held() ? i < numbers() ? i + 1 : 0 : numbered.indexOf(channel) + 1;
            boolean focus = i == at, carried = focus && held();
            p.box(x, y, WIDE, TALL, 13, number > 0 ? 0xFF1B3444 : 0x12FFFFFF, carried ? SKY : focus ? WHITE : number > 0 ? 0x9072D6EC : 0x14FFFFFF, carried ? 4 : focus ? 2.5f : 1);
            Tile.draw(p, channel.name(), channel.key(), x + 10, y + 9, WIDE - 20, 44, 15);
            p.text(channel.name(), x + 10, y + 68, 11, 650, number > 0 || focus ? WHITE : SUB, WIDE - 20);
            p.text(NetworkCatalogue.muxName(channel), x + 10, y + 82, 9.5f, 650, number > 0 || focus ? SKY : SUB, WIDE - 20);
            // The card under the selection shows the number it would get.
            if (carried) {
                badge(p, String.valueOf(i + 1), x + 5, y + 5, true);
                badge(p, "← →", x + WIDE - 5 - Math.max(24, p.width("← →", 14, 800) + 14), y + 5, true);
            } else if (number > 0 || focus && !held()) badge(p, String.valueOf(number > 0 ? number : numbered.size() + 1), x + 5, y + 5, number > 0);
        }
        int all = (cards.size() + ACROSS - 1) / ACROSS;
        if (all > DOWN) {
            float tall = DOWN * (TALL + GAP) - GAP;
            p.box(937, TOP, 5, tall, 2.5f, 0x26FFFFFF, 0, 0);
            p.box(937, TOP + tall * top / all, 5, tall * DOWN / all, 2.5f, 0xE6FFFFFF, 0, 0);
        }
        p.text(held() ? Say.it("← → ↑ ↓ posouvat  ·  OK položit  ·  Zpět vrátit", "← → ↑ ↓ move  ·  OK put down  ·  Back undo") : Say.it("OK dát číslo, znovu OK zrušit  ·  podržet OK stanici přesunout  ·  Zpět hotovo, ukázat seznam", "OK give a number, OK again take it away  ·  hold OK to move  ·  Back done, show the list"), 40, 526, 11, 500, 0xB8FFFFFF, 880);
    }

    private static void badge(Paper p, String number, float x, float y, boolean given) {
        float w = Math.max(24, p.width(number, 14, 800) + 14);
        p.box(x, y, w, 24, 12, given ? SKY : 0xF007101A, given ? DARK : SKY, 1.5f);
        p.text(number, x + (w - p.width(number, 14, 800)) / 2, y + 17, 14, 800, given ? DARK : SKY, 0);
    }
}

package online.soovee.tv;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.tv.TvContract;

import java.util.List;

/** Answers ADB with what the TV lets this app read. Nothing shows on the screen and the tuner stays untouched. */
public class ReportReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        PendingResult answer = goAsync();
        new Thread(() -> {
            StringBuilder text = new StringBuilder("\n");
            try {
                write(context, text);
            } catch (RuntimeException refused) {
                text.append("refused: ").append(refused).append('\n');
            }
            answer.setResultData(text.toString());
            answer.finish();
        }, "report").start();
    }

    private static void write(Context context, StringBuilder text) {
        text.append("allowed: ").append(Catalog.allowed(context)).append('\n');
        for (String input : Catalog.inputs(context)) text.append("input: ").append(input).append('\n');
        List<Channel> channels = Catalog.channels(context);
        text.append(Report.channels(channels));
        for (Channel.Kind kind : Channel.Kind.values()) {
            text.append("  ").append(kind).append(": ").append(Channel.of(channels, kind).size()).append('\n');
        }
        int logos = 0;
        for (Channel channel : channels) if (Catalog.logo(context, channel.id()) != null) logos++;
        text.append("logos: ").append(logos).append('\n');
        text.append(Catalog.everything(context, TvContract.Channels.CONTENT_URI).text("channel facts"));
        text.append(Catalog.everything(context, TvContract.Programs.CONTENT_URI).text("programme facts"));
        for (Channel channel : Names.tidy(channels)) {
            text.append("shown: ").append(channel.id()).append(' ').append(channel.number()).append(' ').append(channel.name()).append('\n');
        }
        long now = System.currentTimeMillis();
        for (Channel channel : channels.subList(0, Math.min(Report.CHANNELS_LISTED, channels.size()))) {
            text.append(Report.line(channel, Catalog.guide(context, channel.id(), now), now)).append('\n');
        }
        if (!channels.isEmpty()) {
            text.append("hand over: ").append(Catalog.handOverTargets(context, channels.get(0).id())).append('\n');
        }
        text.append("events:\n").append(Events.text()).append('\n');
    }
}

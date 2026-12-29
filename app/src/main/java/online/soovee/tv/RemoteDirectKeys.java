package online.soovee.tv;

import android.view.KeyEvent;

/** Direct receiver mode deliberately separate from local navigation. Hold OK for local missing keys, hold BACK to leave. */
final class RemoteDirectKeys {
    enum Action { IGNORE, COMMAND, LOCAL_KEYS, LEAVE }
    record Route(Action action,ReceiverClient.Key key) { }
    private static Route command(ReceiverClient.Key key){return new Route(Action.COMMAND,key);}
    static Route route(boolean active,int code,boolean longPress){
        if(!active)return new Route(Action.IGNORE,null);
        if(code==KeyEvent.KEYCODE_ESCAPE)return new Route(Action.LEAVE,null);
        if(code==KeyEvent.KEYCODE_BACK)return longPress?new Route(Action.LEAVE,null):command(ReceiverClient.Key.EXIT);
        if(code==KeyEvent.KEYCODE_DPAD_CENTER||code==KeyEvent.KEYCODE_ENTER)return longPress?new Route(Action.LOCAL_KEYS,null):command(ReceiverClient.Key.OK);
        return switch(code){
            case KeyEvent.KEYCODE_DPAD_UP -> command(ReceiverClient.Key.UP);
            case KeyEvent.KEYCODE_DPAD_DOWN -> command(ReceiverClient.Key.DOWN);
            case KeyEvent.KEYCODE_DPAD_LEFT -> command(ReceiverClient.Key.LEFT);
            case KeyEvent.KEYCODE_DPAD_RIGHT -> command(ReceiverClient.Key.RIGHT);
            case KeyEvent.KEYCODE_MENU -> command(ReceiverClient.Key.MENU);
            case KeyEvent.KEYCODE_INFO -> command(ReceiverClient.Key.INFO);
            case KeyEvent.KEYCODE_PROG_RED -> command(ReceiverClient.Key.RED);
            case KeyEvent.KEYCODE_PROG_GREEN -> command(ReceiverClient.Key.GREEN);
            case KeyEvent.KEYCODE_PROG_YELLOW -> command(ReceiverClient.Key.YELLOW);
            case KeyEvent.KEYCODE_PROG_BLUE -> command(ReceiverClient.Key.BLUE);
            case KeyEvent.KEYCODE_CHANNEL_UP -> command(ReceiverClient.Key.CHANNEL_UP);
            case KeyEvent.KEYCODE_CHANNEL_DOWN -> command(ReceiverClient.Key.CHANNEL_DOWN);
            case KeyEvent.KEYCODE_0 -> command(ReceiverClient.Key.ZERO);
            case KeyEvent.KEYCODE_1 -> command(ReceiverClient.Key.ONE);
            case KeyEvent.KEYCODE_2 -> command(ReceiverClient.Key.TWO);
            case KeyEvent.KEYCODE_3 -> command(ReceiverClient.Key.THREE);
            case KeyEvent.KEYCODE_4 -> command(ReceiverClient.Key.FOUR);
            case KeyEvent.KEYCODE_5 -> command(ReceiverClient.Key.FIVE);
            case KeyEvent.KEYCODE_6 -> command(ReceiverClient.Key.SIX);
            case KeyEvent.KEYCODE_7 -> command(ReceiverClient.Key.SEVEN);
            case KeyEvent.KEYCODE_8 -> command(ReceiverClient.Key.EIGHT);
            case KeyEvent.KEYCODE_9 -> command(ReceiverClient.Key.NINE);
            default -> new Route(Action.IGNORE,null);
        };
    }
}

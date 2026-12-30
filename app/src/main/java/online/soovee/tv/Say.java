package online.soovee.tv;

/** The texts of the screens in both languages, side by side, so that they can be drawn and tested without Android. */
final class Say {
    static volatile boolean czech = true;

    private Say() { }

    static String it(String cs, String en) {
        return czech ? cs : en;
    }

    /** Czech counts in three ways: 1 kanál, 2 kanály, 5 kanálů. */
    static String count(int n, String one, String few, String many, String single, String plural) {
        return n + " " + (czech ? n == 1 ? one : n > 1 && n < 5 ? few : many : n == 1 ? single : plural);
    }
}

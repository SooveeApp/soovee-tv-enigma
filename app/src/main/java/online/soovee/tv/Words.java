package online.soovee.tv;

/** The texts the screens need, so they can be drawn without Android. */
record Words(String channels, String guide, String radios, String favourites, String allChannels, String next,
             String noProgramme, String running, String tracks, String loading, String sideAll, String sideFavourites) {
    static Words usual() {
        return new Words(Say.it("Kanály", "Channels"), Say.it("Program", "Guide"), Say.it("Rádia", "Radios"), Say.it("Oblíbené kanály", "Favourite channels"), Say.it("Všechny kanály", "All channels"),
                Say.it("Potom: %s", "Next %s"), Say.it("Program není k dispozici", "No programme data"), Say.it("běží %d minut", "on for %d min"), Say.it("Zvuk a titulky", "Sound and subtitles"),
                Say.it("Načítám kanály…", "Reading channels…"), Say.it("všechny", "all"), Say.it("oblíbené", "favourites"));
    }
}

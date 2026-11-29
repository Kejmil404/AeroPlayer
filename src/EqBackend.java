/** Dostep do sprzetowego korektora (oddzielony, bo JSR-234 moze nie istniec w telefonie). */
interface EqBackend {
    /** Podlacza korektor do odtwarzacza; false = brak korektora. */
    boolean attach(Object player);
    void detach();
    int bands();
    /** Srodkowa czestotliwosc pasma w Hz. */
    int freq(int band);
    int minMb();
    int maxMb();
    void level(int band, int mB);
    void enable(boolean on);
    String describe();
}

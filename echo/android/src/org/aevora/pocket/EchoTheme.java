package org.aevora.pocket;

/** Contrast-checked palettes shared by the chat, composer and application dialogs. */
enum EchoTheme {
    MIDNIGHT("Midnight", false, 0xff101825, 0xff172334, 0xff1e2d42, 0xff111c2c,
        0xffeff6fb, 0xffb7c9dd, 0xffa0efdb, 0xff0c3328, 0xff3d526a),
    DAYLIGHT("Daylight", true, 0xfff7f7f0, 0xfffcfcf5, 0xffebeee4, 0xffffffff,
        0xff192a29, 0xff455c58, 0xff166a58, 0xffffffff, 0xff79918a),
    FOREST("Forest", false, 0xff11221d, 0xff172d25, 0xff223c30, 0xff142920,
        0xfff3f4df, 0xffbecdbd, 0xffe0e49c, 0xff293314, 0xff577665),
    VIOLET("Violet", false, 0xff1a1528, 0xff241c37, 0xff312543, 0xff21192f,
        0xfff8f0ff, 0xffccbdde, 0xffddc4ff, 0xff3b2a57, 0xff67527f),
    DAWN("Dawn", true, 0xfffff5eb, 0xfffffaf4, 0xfff6e3d7, 0xfffffbf6,
        0xff39251f, 0xff694b40, 0xff963e2c, 0xfffff8f3, 0xff997365),
    PORCELAIN("Porcelain", true, 0xffedf3fa, 0xfff4f8ff, 0xffdce8f7, 0xfffcfdff,
        0xff172e46, 0xff455c76, 0xff1a528d, 0xfff4f8ff, 0xff6f859e),
    GRAPHITE("Graphite", false, 0xff141517, 0xff1d1f23, 0xff282c32, 0xff191b1f,
        0xfff1f4fb, 0xffc3cad7, 0xffc3ddff, 0xff152e50, 0xff677180),
    EMBER("Ember", false, 0xff231718, 0xff2f2021, 0xff402b2b, 0xff291c1e,
        0xfffff0ea, 0xffe1bfb7, 0xffffbd95, 0xff4c2519, 0xff8b5d55);

    final String label;
    final boolean light;
    final int background, upper, surface, field, text, muted, accent, accentInk, outline;

    EchoTheme(String label, boolean light, int background, int upper, int surface, int field,
              int text, int muted, int accent, int accentInk, int outline) {
        this.label = label;
        this.light = light;
        this.background = background;
        this.upper = upper;
        this.surface = surface;
        this.field = field;
        this.text = text;
        this.muted = muted;
        this.accent = accent;
        this.accentInk = accentInk;
        this.outline = outline;
    }

    static EchoTheme saved(String name) {
        for (EchoTheme theme : values()) if (theme.name().equals(name)) return theme;
        return MIDNIGHT;
    }
}

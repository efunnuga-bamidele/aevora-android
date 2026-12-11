package org.aevora.pocket;

import android.content.Context;
import static org.aevora.pocket.PetActivities.*;
import android.content.SharedPreferences;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

enum PetCompanion {
    ORIGINAL("Original", null, 2, 1, 0),
    ORBIT("Orbit · round explorer", "orbit", STARGAZE, STUDY, CHARGE),
    EMBER("Ember · fox scout", "ember", CAMP, 2, CHARGE),
    CLOVER("Clover · rabbit tinkerer", "clover", GARDEN, STUDY, CHARGE),
    BOLT("Bolt · rover mechanic", "bolt", 1, 2, CHARGE),
    FOX("Maple · fox", "maple", GARDEN, CAMP, PAINT),
    ALIEN("Pip · alien", "pip", STARGAZE, STUDY, MIX),
    HUMAN("Rowan · fantasy adventurer", "rowan", CAMP, STUDY, STARGAZE),
    ANIME("Mika · ninja", "mika", BALANCE, PAINT, STUDY),
    TRAVELLER("Dele · traveller", "dele-traveller", CAMP, STARGAZE, STUDY),
    TECH("Dele · techwear", "dele-tech", MIX, CHARGE, STUDY),
    MAKER("Dele · fantasy engineer", "dele-maker", 2, 1, PAINT),
    ENGINEER("Dele · field engineer (hi-vis)", "dele-engineer", 2, 1, CHARGE),
    AEVORA("Dele · Aevora blue", "dele-aevora", STUDY, MIX, CHARGE),
    SMART("Dele · smart casual", "dele-smart", STUDY, STARGAZE, CAMP),
    WEEKEND("Dele · weekend green", "dele-weekend", GARDEN, CAMP, PAINT),
    MONO("Dele · monochrome", "dele-mono", MIX, STUDY, BALANCE);

    final String label;
    final String sheet;
    private final int[] activities;

    PetCompanion(String label, String sheet, int... activities) {
        this.label = label;
        this.sheet = sheet;
        this.activities = activities;
    }

    int nextActivity(int previous, java.util.Random random) {
        if (previous < 0) return activities[0];
        int index = random.nextInt(activities.length);
        if (activities[index] == previous) index = (index + 1) % activities.length;
        return activities[index];
    }

    static PetCompanion[] available(Context context) {
        List<String> files;
        try {
            files = Arrays.asList(context.getAssets().list("companions"));
        } catch (IOException error) {
            files = java.util.Collections.emptyList();
        }
        List<PetCompanion> choices = new ArrayList<>();
        for (PetCompanion pet : values()) {
            if (pet.sheet == null || files.contains(pet.sheet + ".png")) choices.add(pet);
        }
        return choices.toArray(new PetCompanion[0]);
    }

    static PetCompanion selected(PetCompanion[] choices, SharedPreferences settings) {
        String saved = settings.getString("companion", ORIGINAL.name());
        for (PetCompanion pet : choices) {
            if (pet.name().equals(saved)) return pet;
        }
        return ORIGINAL;
    }
}

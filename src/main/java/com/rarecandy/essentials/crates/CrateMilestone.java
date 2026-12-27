package com.rarecandy.essentials.crates;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record CrateMilestone(
        int opensRequired,
        boolean repeatable,
        String displayName,
        List<String> commands
) {
    public CrateMilestone {
        opensRequired = Math.max(1, opensRequired);
        displayName = (displayName == null || displayName.isBlank())
                ? "&eMilestone (" + opensRequired + " opens)"
                : displayName;
        commands = commands == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(commands));
    }

    public boolean matchesOpenCount(int totalOpened) {
        if (totalOpened <= 0) {
            return false;
        }
        if (repeatable) {
            return totalOpened % opensRequired == 0;
        }
        return totalOpened == opensRequired;
    }
}

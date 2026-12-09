package com.hackcamp.data_quality_sentinel.rules;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** This class will fail a row when a value isn't on the approved list (e.g., "status 'Maybe' is not Active or Inactive"). */
public final class AllowedValuesRule extends ColumnRule {

    private static final int MAX_LISTED_IN_MESSAGE = 5;

    private final List<String> allowedValues;
    private final Set<String> allowedLowerCase = new LinkedHashSet<>();

    public AllowedValuesRule(String columnName, int columnIndex, List<String> allowedValues) {
        super(columnName, columnIndex);
        if (allowedValues == null || allowedValues.isEmpty()) {
            throw new IllegalArgumentException("Give at least one allowed value.");
        }
        this.allowedValues = List.copyOf(allowedValues);
        for (String allowed : allowedValues) {
            allowedLowerCase.add(Values.clean(allowed).toLowerCase(Locale.ROOT));
        }
    }

    public List<String> getAllowedValues() {
        return allowedValues;
    }

    @Override
    public String check(List<String> row) {
        String value = Values.clean(valueIn(row));
        // "active " and "ACTIVE" both match "Active", because real files are messy.
        if (value.isEmpty() || allowedLowerCase.contains(value.toLowerCase(Locale.ROOT))) {
            return null;
        }
        return getColumnName() + " '" + Values.show(value) + "' is not " + listWithOr();
    }

    /** ["A", "B", "C"] becomes "A, B or C". */
    private String listWithOr() {
        List<String> shown = allowedValues.stream().limit(MAX_LISTED_IN_MESSAGE).map(Values::show).toList();
        String text;
        if (shown.size() == 1) {
            text = shown.get(0);
        } else {
            text = String.join(", ", shown.subList(0, shown.size() - 1)) + " or " + shown.get(shown.size() - 1);
        }
        return allowedValues.size() > MAX_LISTED_IN_MESSAGE ? "one of " + text + "..." : text;
    }
}

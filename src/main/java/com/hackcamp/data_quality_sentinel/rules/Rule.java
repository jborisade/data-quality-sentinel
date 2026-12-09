package com.hackcamp.data_quality_sentinel.rules;

import java.util.List;

/** This interface will be used by every quality rule (e.g., NotNullRule, RangeRule). */
public interface Rule {

    /** Returns why the row fails (e.g., "email is empty"), or null when the row passes. */
    String check(List<String> row);
}

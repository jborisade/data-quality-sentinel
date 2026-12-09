package com.hackcamp.data_quality_sentinel.rules;

import com.hackcamp.data_quality_sentinel.model.ActiveRuleSnapshot;
import com.hackcamp.data_quality_sentinel.model.RuleParameters;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** This class will turn a saved rule into the right Rule object (e.g., RANGE becomes a RangeRule). */
@Component
public class RuleFactory {

    private final Clock clock;

    public RuleFactory() {
        this(Clock.system(ZoneId.of("Europe/London")));
    }

    /** Tests pass a fixed clock so "in the future" always means the same thing. */
    public RuleFactory(Clock clock) {
        this.clock = clock;
    }

    /**
     * Checks the saved settings again before a run starts. The rules table
     * isn't trusted, so a bad row in the database is refused here too.
     */
    public RuleParameters checkSettings(ActiveRuleSnapshot rule) {
        if (rule == null || rule.type() == null) {
            throw new IllegalArgumentException("A saved rule has no rule type.");
        }
        return RuleParameters.fromMap(rule.type(), rule.params(), null);
    }

    /**
     * Builds the Rule. repeatedValues is only needed for UNIQUE and
     * referenceValues only for FOREIGN_KEY; pass null for the others.
     */
    public Rule create(ActiveRuleSnapshot rule, List<String> columnNames,
                       Set<String> repeatedValues, Set<String> referenceValues) {
        RuleParameters params = checkSettings(rule);
        Map<String, Object> settings = params.settings();
        String column = rule.columnName();
        int index = rule.columnIndex();

        return switch (rule.type()) {
            case NOT_NULL -> new NotNullRule(column, index);
            case UNIQUE -> new UniqueRule(column, index, repeatedValues);
            case DATA_TYPE -> new DataTypeRule(column, index,
                    DataTypeRule.DataType.fromValue((String) settings.get("dataType")));
            case RANGE -> new RangeRule(column, index, params.min(), params.max());
            case LENGTH -> new LengthRule(column, index,
                    (Integer) settings.get("minLength"), (Integer) settings.get("maxLength"));
            // Shane's FORMAT rule (EMAIL) is kept so rules already saved still work.
            case FORMAT -> new PatternRule(column, index, PatternRule.NamedPattern.EMAIL, null);
            case PATTERN -> new PatternRule(column, index,
                    PatternRule.NamedPattern.valueOf((String) settings.get("pattern")),
                    (String) settings.get("regex"));
            case ALLOWED_VALUES -> new AllowedValuesRule(column, index, toTextList(settings.get("values")));
            case DATE -> new DateRule(column, index,
                    DateStyle.fromLabel((String) settings.get("format")),
                    (Boolean) settings.get("notInFuture"), clock);
            case DATE_RANGE -> new DateRangeRule(column, index,
                    java.time.LocalDate.parse((String) settings.get("minDate")),
                    java.time.LocalDate.parse((String) settings.get("maxDate")));
            case CROSS_COLUMN -> {
                String other = (String) settings.get("otherColumn");
                yield new CrossColumnRule(column, index, other, findColumn(columnNames, other),
                        CrossColumnRule.Operator.valueOf((String) settings.get("operator")));
            }
            case FOREIGN_KEY -> new ForeignKeyRule(column, index, referenceValues);
        };
    }

    /** Finds a column's 1-based position by its exact header; two columns with the same name are refused. */
    public static int findColumn(List<String> columnNames, String name) {
        int found = -1;
        for (int i = 0; i < columnNames.size(); i++) {
            if (columnNames.get(i).equals(name)) {
                if (found != -1) {
                    throw new IllegalArgumentException("The dataset has two columns called " + name + ".");
                }
                found = i + 1;
            }
        }
        if (found == -1) {
            throw new IllegalArgumentException("The column " + name + " does not exist in this dataset.");
        }
        return found;
    }

    private static List<String> toTextList(Object value) {
        return ((List<?>) value).stream().map(String.class::cast).toList();
    }
}

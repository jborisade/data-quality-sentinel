package com.hackcamp.data_quality_sentinel.rules;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** This class will fail a row when the cell has the wrong type (e.g., "age 'abc' is not a number"). */
public final class DataTypeRule extends ColumnRule {

    /** The only types a user can ask for. */
    public enum DataType {
        NUMBER("a number"),
        INTEGER("a whole number"),
        DATE("a date (yyyy-MM-dd)"),
        BOOLEAN("true or false");

        private final String description;

        DataType(String description) {
            this.description = description;
        }

        public String getDescription() {
            return description;
        }

        public static DataType fromValue(String value) {
            try {
                return DataType.valueOf(value);
            } catch (IllegalArgumentException | NullPointerException exception) {
                throw new IllegalArgumentException("Choose a data type: NUMBER, INTEGER, DATE or BOOLEAN.");
            }
        }
    }

    private static final Set<String> BOOLEAN_WORDS =
            Set.of("true", "false", "yes", "no", "y", "n", "1", "0");

    private final DataType dataType;

    public DataTypeRule(String columnName, int columnIndex, DataType dataType) {
        super(columnName, columnIndex);
        this.dataType = dataType;
    }

    public DataType getDataType() {
        return dataType;
    }

    @Override
    public String check(List<String> row) {
        String value = valueIn(row);
        // Empty cells are NotNullRule's job, so this rule skips them.
        if (Values.isEmpty(value) || hasRightType(value)) {
            return null;
        }
        return getColumnName() + " '" + Values.show(value) + "' is not " + dataType.getDescription();
    }

    private boolean hasRightType(String value) {
        return switch (dataType) {
            case NUMBER -> Values.toNumber(value) != null;
            case INTEGER -> isWholeNumber(Values.toNumber(value));
            case DATE -> DateStyle.ISO.parse(value) != null;
            case BOOLEAN -> BOOLEAN_WORDS.contains(Values.clean(value).toLowerCase(Locale.ROOT));
        };
    }

    private static boolean isWholeNumber(BigDecimal number) {
        // 12.0 counts as whole, 12.5 doesn't.
        return number != null && number.stripTrailingZeros().scale() <= 0;
    }
}

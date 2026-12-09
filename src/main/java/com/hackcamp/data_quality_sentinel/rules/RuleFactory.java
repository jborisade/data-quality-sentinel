package com.hackcamp.data_quality_sentinel.rules; //location of the class file

import org.springframework.stereotype.Component;
import com.hackcamp.data_quality_sentinel.model.RuleDefinition;

/**
 * This class will turn a saved rule into the right Rule object (e.g., "NOT_NULL" becomes a NotNullRule).
 */
@Component
public class RuleFactory {

    public Rule create(RuleDefinition def) {
        return switch (def.getType()) {
            case "NOT_NULL" -> new NotNullRule(); //checks that the value is not empty
            case "UNIQUE"   -> new UniqueRule(); //checks that that they are no duplicate
            default -> throw new IllegalArgumentException("Unknown rule type: " + def.getType()); //stops if the type is unknown
        };
    }
}

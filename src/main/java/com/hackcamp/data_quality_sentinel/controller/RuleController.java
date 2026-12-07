package com.hackcamp.data_quality_sentinel.controller; //location of this class file in the controller folder.

import java.util.Set;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import com.hackcamp.data_quality_sentinel.repository.RuleRepository;
import com.hackcamp.data_quality_sentinel.service.RuleEngine;
import com.hackcamp.data_quality_sentinel.model.RuleDefinition;


/**
 * This class will connect the rules page to the backend (e.g., add a rule,
 * delete it, or run them all).
 */
@Controller
@RequestMapping("/datasets/{datasetId}/rules") // every address in this class starts with this
public class RuleController {

    private static final Set<String> ALLOWED_TYPES = Set.of("NOT_NULL", "UNIQUE"); // the only rule types a user can
                                                                                   // pick
    private final RuleRepository repo;
    private final RuleEngine engine;

    public RuleController(RuleRepository repo, RuleEngine engine) {
        this.repo = repo;
        this.engine = engine;
    }

    // opens the rules page with the rules already saved for this dataset
    @GetMapping
    public String showRules(@PathVariable Long datasetId, Model model) {
        // TODO: check the dataset belongs to the logged-in user (Godfrey's helper)
        model.addAttribute("datasetId", datasetId);
        model.addAttribute("rules", repo.findByDatasetId(datasetId));
        return "rules"; // templates/rules.html, built with Shane
    }

    // saves the rule the user picked on the page (which column and which type)
    @PostMapping
    public String addRule(@PathVariable Long datasetId,
            @RequestParam Long columnId,
            @RequestParam String type) {
        if (!ALLOWED_TYPES.contains(type)) { // refuses any type we don't know
            throw new IllegalArgumentException("Unknown rule type");
        }
        RuleDefinition def = new RuleDefinition();
        def.setDatasetId(datasetId);
        def.setColumnId(columnId);
        def.setType(type);
        def.setName(type); // rule_name can't be empty
        repo.save(def);
        return "redirect:/datasets/" + datasetId + "/rules"; // goes back to the rules page
    }

    @PostMapping("/{ruleId}/delete")
    public String deleteRule(@PathVariable Long datasetId, @PathVariable Long ruleId) {
        repo.deleteById(datasetId, ruleId); // only deletes it if it belongs to this dataset
        return "redirect:/datasets/" + datasetId + "/rules";
    }

    // runs every rule and sends the result back to the page
    @PostMapping("/run")
    public String runRules(@PathVariable Long datasetId, Model model) {
        model.addAttribute("datasetId", datasetId);
        model.addAttribute("rules", repo.findByDatasetId(datasetId));
        model.addAttribute("result", engine.run(datasetId));
        return "rules";
    }
}

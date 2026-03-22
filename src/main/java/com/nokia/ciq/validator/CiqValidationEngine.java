package com.nokia.ciq.validator;

import com.nokia.ciq.reader.model.CiqIndex;
import com.nokia.ciq.reader.model.CiqRow;
import com.nokia.ciq.reader.model.CiqSheet;
import com.nokia.ciq.reader.store.CiqDataStore;
import com.nokia.ciq.validator.config.ColumnRule;
import com.nokia.ciq.validator.config.ConditionalRequired;
import com.nokia.ciq.validator.config.CrossRef;
import com.nokia.ciq.validator.config.IntRange;
import com.nokia.ciq.validator.config.SheetRules;
import com.nokia.ciq.validator.config.ValidationRulesConfig;
import com.nokia.ciq.validator.model.SheetValidationResult;
import com.nokia.ciq.validator.model.ValidationError;
import com.nokia.ciq.validator.model.ValidationReport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Validates CIQ JSON data (via {@link CiqDataStore}) against a {@link ValidationRulesConfig}.
 *
 * <p>Validation order per sheet:
 * <ol>
 *   <li>Global checks: index sheet completeness, node ID presence</li>
 *   <li>Per-row, per-column checks: required, allowedValues, minLength, maxLength,
 *       pattern, integer, range, allowedRanges, requiredWhen, crossRef</li>
 * </ol>
 */
public class CiqValidationEngine {

    private static final Logger log = LoggerFactory.getLogger(CiqValidationEngine.class);

    private final CiqDataStore store;
    private final ValidationRulesConfig rules;

    /** Cache for cross-ref lookups: sheetName → set of values in the referenced column. */
    private final Map<String, Set<String>> crossRefCache = new HashMap<>();

    public CiqValidationEngine(CiqDataStore store, ValidationRulesConfig rules) {
        this.store = store;
        this.rules = rules;
    }

    public ValidationReport validate(String nodeType, String activity) throws IOException {
        ValidationReport report = new ValidationReport();
        report.setNodeType(nodeType);
        report.setActivity(activity);

        CiqIndex index = store.getIndex();

        // --- Global checks ---
        if (rules.isValidateIndexSheets()) {
            checkIndexSheets(index, report);
        }

        // Build valid node set for node-ID validation
        Set<String> validNodes = index.getNiamMapping().keySet();

        // --- Per-sheet validation ---
        for (String tableName : index.getAllTables()) {
            CiqSheet sheet = store.getSheet(tableName);
            SheetValidationResult result = new SheetValidationResult();
            result.setSheetName(tableName);
            result.setStatus("PASSED");

            if (sheet == null) {
                result.setStatus("FAILED");
                result.addError(new ValidationError(0, "-", null,
                        "JSON file for sheet '" + tableName + "' not found"));
                report.getSheets().add(result);
                continue;
            }

            result.setRowsChecked(sheet.getRows().size());

            SheetRules sheetRules = rules.getSheets() != null
                    ? rules.getSheets().get(tableName) : null;

            for (CiqRow row : sheet.getRows()) {
                // Node-ID check (global, no YAML rule needed)
                if (rules.isValidateNodeIds()) {
                    String node = row.get("Node");
                    if (node != null && !validNodes.isEmpty() && !validNodes.contains(node)) {
                        result.addError(new ValidationError(row.getRowNumber(), "Node", node,
                                "Node '" + node + "' not found in Node_ID sheet. Valid nodes: " + validNodes));
                    }
                }

                // Column rules from YAML
                if (sheetRules != null) {
                    for (Map.Entry<String, ColumnRule> entry : sheetRules.getColumns().entrySet()) {
                        String colName = entry.getKey();
                        ColumnRule rule = entry.getValue();
                        String value = row.get(colName);
                        validateCell(row, colName, value, rule, index, result);
                    }
                }
            }

            log.info("Sheet '{}': {} rows, {} error(s)", tableName,
                    result.getRowsChecked(), result.getErrors().size());
            report.getSheets().add(result);
        }

        report.finalise();
        if ("PASSED".equals(report.getStatus())) {
            report.populateGroupingSummary(index);
            log.info("NODE_NAMES={}", String.join(",", report.getNodeNames()));
            log.info("TOTAL_NODES_COUNT={}", report.getTotalNodesCount());
            log.info("CHILD_ORDERS={}", String.join(",", report.getChildOrders()));
            log.info("CHILD_ORDERS_COUNT={}", report.getChildOrdersCount());
        }
        log.info("Validation complete: {} — {} error(s)", report.getStatus(), report.getTotalErrors());
        return report;
    }

    // -------------------------------------------------------------------------
    // Global checks
    // -------------------------------------------------------------------------

    private void checkIndexSheets(CiqIndex index, ValidationReport report) throws IOException {
        List<String> indexTables     = index.getAllTables();
        List<String> availableSheets = store.getAvailableSheets();

        // Tables listed in the index that have no corresponding JSON file
        for (String table : indexTables) {
            if (!availableSheets.contains(table)) {
                report.getGlobalErrors().add(
                        "Table '" + table + "' listed in Index but no JSON file found");
            }
        }

        // JSON files present that are not listed in the index
        for (String sheet : availableSheets) {
            if (!indexTables.contains(sheet)) {
                report.getGlobalErrors().add(
                        "JSON file found for sheet '" + sheet + "' but it is not listed in the Index");
            }
        }

        // Count mismatch summary
        if (indexTables.size() != availableSheets.size()) {
            report.getGlobalErrors().add(
                    "Sheet count mismatch: Index lists " + indexTables.size() +
                    " table(s) but " + availableSheets.size() + " JSON file(s) found");
        }
    }

    // -------------------------------------------------------------------------
    // Per-cell validation
    // -------------------------------------------------------------------------

    private void validateCell(CiqRow row, String colName, String value,
                               ColumnRule rule, CiqIndex index,
                               SheetValidationResult result) {
        boolean isBlank = value == null || value.trim().isEmpty();

        // required
        if (rule.isRequired() && isBlank) {
            result.addError(new ValidationError(row.getRowNumber(), colName, value,
                    "Column '" + colName + "' is required but is empty"));
            return; // no further checks on blank required field
        }

        // requiredWhen
        ConditionalRequired rw = rule.getRequiredWhen();
        if (rw != null && isBlank) {
            String triggerVal = row.get(rw.getColumn());
            if (rw.getValue().equalsIgnoreCase(triggerVal)) {
                result.addError(new ValidationError(row.getRowNumber(), colName, value,
                        "Column '" + colName + "' is required when " +
                        rw.getColumn() + "=" + rw.getValue() + " but is empty"));
                return;
            }
        }

        // Skip remaining checks for blank values
        if (isBlank) return;

        // allowedValues (case-insensitive)
        List<String> allowed = rule.getAllowedValues();
        if (allowed != null && !allowed.isEmpty()) {
            boolean found = false;
            for (String a : allowed) {
                if (a != null && a.equalsIgnoreCase(value)) { found = true; break; }
            }
            if (!found) {
                result.addError(new ValidationError(row.getRowNumber(), colName, value,
                        "Value '" + value + "' not in allowed values: " + allowed));
            }
        }

        // minLength / maxLength
        if (rule.getMinLength() != null && value.length() < rule.getMinLength()) {
            result.addError(new ValidationError(row.getRowNumber(), colName, value,
                    "Value length " + value.length() + " is below minimum length " + rule.getMinLength()));
        }
        if (rule.getMaxLength() != null && value.length() > rule.getMaxLength()) {
            result.addError(new ValidationError(row.getRowNumber(), colName, value,
                    "Value length " + value.length() + " exceeds maximum length " + rule.getMaxLength()));
        }

        // integer + range
        if (rule.isInteger()) {
            try {
                long num = Long.parseLong(value.trim());
                if (rule.getMinValue() != null && num < rule.getMinValue()) {
                    result.addError(new ValidationError(row.getRowNumber(), colName, value,
                            "Value " + num + " is below minimum " + rule.getMinValue()));
                }
                if (rule.getMaxValue() != null && num > rule.getMaxValue()) {
                    result.addError(new ValidationError(row.getRowNumber(), colName, value,
                            "Value " + num + " exceeds maximum " + rule.getMaxValue()));
                }
            } catch (NumberFormatException e) {
                result.addError(new ValidationError(row.getRowNumber(), colName, value,
                        "Value '" + value + "' is not a valid integer"));
            }
        }

        // allowedRanges — value must be an integer falling in at least one range
        List<IntRange> ranges = rule.getAllowedRanges();
        if (ranges != null && !ranges.isEmpty()) {
            try {
                long num = Long.parseLong(value.trim());
                boolean inRange = false;
                for (IntRange r : ranges) {
                    if (num >= r.getMin() && num <= r.getMax()) { inRange = true; break; }
                }
                if (!inRange) {
                    result.addError(new ValidationError(row.getRowNumber(), colName, value,
                            "Value " + num + " is not within any allowed range: " + ranges));
                }
            } catch (NumberFormatException e) {
                result.addError(new ValidationError(row.getRowNumber(), colName, value,
                        "Value '" + value + "' is not a valid integer"));
            }
        }

        // regex pattern
        if (rule.getPattern() != null) {
            try {
                if (!Pattern.compile(rule.getPattern()).matcher(value).matches()) {
                    result.addError(new ValidationError(row.getRowNumber(), colName, value,
                            "Value '" + value + "' does not match pattern: " + rule.getPattern()));
                }
            } catch (PatternSyntaxException e) {
                log.warn("Invalid pattern '{}' in rules for column '{}': {}",
                        rule.getPattern(), colName, e.getMessage());
            }
        }

        // crossRef
        CrossRef ref = rule.getCrossRef();
        if (ref != null) {
            Set<String> validValues = resolveCrossRef(ref, index);
            if (validValues != null && !validValues.isEmpty() && !validValues.contains(value)) {
                result.addError(new ValidationError(row.getRowNumber(), colName, value,
                        "Value '" + value + "' not found in " +
                        ref.getSheet() + "." + ref.getColumn() +
                        ". Valid values: " + validValues));
            }
        }
    }

    // -------------------------------------------------------------------------
    // Cross-reference resolution (with caching)
    // -------------------------------------------------------------------------

    private Set<String> resolveCrossRef(CrossRef ref, CiqIndex index) {
        String cacheKey = ref.getSheet() + "." + ref.getColumn();
        if (crossRefCache.containsKey(cacheKey)) {
            return crossRefCache.get(cacheKey);
        }

        Set<String> values = new HashSet<>();
        try {
            if ("_index".equals(ref.getSheet())) {
                // Special: look up node names from niamMapping
                if ("node".equalsIgnoreCase(ref.getColumn())) {
                    values.addAll(index.getNiamMapping().keySet());
                }
            } else {
                CiqSheet sheet = store.getSheet(ref.getSheet());
                if (sheet != null) {
                    for (CiqRow row : sheet.getRows()) {
                        String v = row.get(ref.getColumn());
                        if (v != null) values.add(v);
                    }
                } else {
                    log.warn("CrossRef sheet '{}' not found", ref.getSheet());
                }
            }
        } catch (IOException e) {
            log.warn("Failed to resolve crossRef {}: {}", cacheKey, e.getMessage());
        }

        crossRefCache.put(cacheKey, values);
        return values;
    }
}

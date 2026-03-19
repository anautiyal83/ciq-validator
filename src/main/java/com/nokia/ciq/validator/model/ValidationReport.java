package com.nokia.ciq.validator.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Top-level validation report for a full CIQ run.
 * Written to {NODE_TYPE}_{ACTIVITY}_validation-report.json.
 */
public class ValidationReport {

    private String nodeType;
    private String activity;
    private String status;          // PASSED | FAILED
    private int totalErrors;
    private List<String> globalErrors = new ArrayList<>();   // index-level errors
    private List<SheetValidationResult> sheets = new ArrayList<>();

    public String getNodeType() { return nodeType; }
    public void setNodeType(String nodeType) { this.nodeType = nodeType; }

    public String getActivity() { return activity; }
    public void setActivity(String activity) { this.activity = activity; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public int getTotalErrors() { return totalErrors; }
    public void setTotalErrors(int totalErrors) { this.totalErrors = totalErrors; }

    public List<String> getGlobalErrors() { return globalErrors; }
    public void setGlobalErrors(List<String> globalErrors) { this.globalErrors = globalErrors; }

    public List<SheetValidationResult> getSheets() { return sheets; }
    public void setSheets(List<SheetValidationResult> sheets) { this.sheets = sheets; }

    /** Recompute status and totalErrors from sheet results. */
    public void finalise() {
        int count = globalErrors.size();
        for (SheetValidationResult s : sheets) {
            count += s.getErrors().size();
            if ("PASSED".equals(s.getStatus()) && s.getErrors().isEmpty()) {
                s.setStatus("PASSED");
            }
        }
        this.totalErrors = count;
        this.status = (count == 0) ? "PASSED" : "FAILED";
    }
}

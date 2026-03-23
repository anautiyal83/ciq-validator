# CIQ Validator — User Manual

## Overview

CIQ Validator validates Nokia CIQ (Customer Installation Questionnaire) JSON data produced by
[ciq-reader](../ciq-reader) against activity-specific YAML rules. It reports every violation by
sheet, row, and column and writes results in JSON, HTML, and/or Excel format.

No code changes are required to support a new node type or activity — add a new YAML rules file.

---

## Prerequisites

| Requirement | Detail |
|---|---|
| Java | 8 or higher |
| CIQ JSON files | Output directory from a successful `ciq-reader` run |
| Validation rules YAML | One file per `{NODE_TYPE}_{ACTIVITY}` combination |

---

## Installation

### CLI use

Use `ciq-validator-1.0.0-cli.jar` — a self-contained fat JAR with all dependencies bundled.

```
java -jar ciq-validator-1.0.0-cli.jar [options]
```

### Library use (Maven)

Add the thin library JAR as a dependency. All internal dependencies (SnakeYAML, Jackson, POI)
are relocated inside the JAR so they never conflict with your application's classpath.

First install to your local Maven repository (or deploy to your Nexus/Artifactory):

```bash
mvn install:install-file \
  -Dfile=ciq-validator-1.0.0.jar \
  -DgroupId=com.nokia \
  -DartifactId=ciq-validator \
  -Dversion=1.0.0 \
  -Dpackaging=jar
```

Then declare the dependency:

```xml
<dependency>
    <groupId>com.nokia</groupId>
    <artifactId>ciq-validator</artifactId>
    <version>1.0.0</version>
</dependency>
```

---

## Prerequisites: CIQ JSON Files

Run `ciq-reader` first to convert the CIQ Excel file into JSON:

```bash
java -jar ciq-reader-1.0.0-cli.jar \
  --file     "96_Fixed_line_SBC_CIQ.xlsx" \
  --output   "json-out" \
  --node-type SBC \
  --activity  FIXED_LINE_CONFIGURATION
```

This produces a directory (`json-out`) containing:
- `SBC_FIXED_LINE_CONFIGURATION_index.json`
- `SBC_FIXED_LINE_CONFIGURATION_CRFTargetList.json`
- `SBC_FIXED_LINE_CONFIGURATION_<TableName>.json`
- … one file per table listed in the Index sheet

Pass this directory as `--json-dir` to the validator.

---

## CLI Usage

```
java -jar ciq-validator-1.0.0-cli.jar \
  --json-dir     <ciq-json-dir>        \
  --node-type    <NODE_TYPE>           \
  --activity     <ACTIVITY>            \
  --rules        <validation-rules.yaml> \
  --output       <report-output-dir>   \
  --format       JSON,HTML,MSEXCEL     \
  --mop-json-dir <mop-json-output-dir>
```

### Arguments

| Argument | Required | Description |
|---|---|---|
| `--json-dir` | Yes | Directory containing JSON files from ciq-reader |
| `--node-type` | Yes | Node type, e.g. `SBC` |
| `--activity` | Yes | Activity name, e.g. `FIXED_LINE_CONFIGURATION` |
| `--rules` | Yes | Path to the YAML validation rules file |
| `--output` | No | Directory for report output files (default: current directory) |
| `--format` | No | Comma-separated output formats: `JSON`, `HTML`, `MSEXCEL` (default: all three) |
| `--mop-json-dir` | No | When provided and validation **PASSES**, writes per-child-order JSON into `<dir>/<NODE>_<CRGroup>/` subfolders for use by the MOP generator |
| `--help` / `-h` | No | Print usage and exit |

### Exit codes

| Code | Meaning |
|---|---|
| `0` | Validation PASSED — no errors found |
| `1` | Validation FAILED — one or more errors, or an unexpected runtime error |

### Examples

```bash
# Validate and produce all three report formats
java -jar ciq-validator-1.0.0-cli.jar \
  --json-dir  json-out \
  --node-type SBC \
  --activity  FIXED_LINE_CONFIGURATION \
  --rules     SBC_FIXED_LINE_CONFIGURATION_validation-rules.yaml \
  --output    reports

# Validate and also segregate JSON by child order for MOP generation
java -jar ciq-validator-1.0.0-cli.jar \
  --json-dir     json-out \
  --node-type    SBC \
  --activity     FIXED_LINE_CONFIGURATION \
  --rules        SBC_FIXED_LINE_CONFIGURATION_validation-rules.yaml \
  --output       reports \
  --mop-json-dir mop-json

# Produce only an HTML report
java -jar ciq-validator-1.0.0-cli.jar \
  --json-dir  json-out \
  --node-type SBC \
  --activity  FIXED_LINE_CONFIGURATION \
  --rules     SBC_FIXED_LINE_CONFIGURATION_validation-rules.yaml \
  --output    reports \
  --format    HTML
```

---

## Java API Usage

```java
import com.nokia.ciq.validator.CiqValidator;
import com.nokia.ciq.validator.CiqValidatorImpl;
import com.nokia.ciq.validator.model.ValidationReport;
import com.nokia.ciq.validator.model.SheetValidationResult;
import com.nokia.ciq.validator.model.ValidationError;
import com.nokia.ciq.validator.report.ReportFormat;

// 1. Create the validator
CiqValidator validator = new CiqValidatorImpl();

// 2. Run validation (with optional child-order JSON segregation)
ValidationReport report = validator.validate(
    "json-out",                                              // ciqJsonDir
    "SBC",                                                   // nodeType
    "FIXED_LINE_CONFIGURATION",                              // activity
    "SBC_FIXED_LINE_CONFIGURATION_validation-rules.yaml",   // rulesFilePath
    "reports",                                               // outputDir
    ReportFormat.parseList("JSON,HTML,MSEXCEL"),             // formats
    "mop-json"                                               // mopJsonOutputDir (null = skip)
);

// 3. Check overall result
System.out.println("Status: " + report.getStatus());        // PASSED or FAILED
System.out.println("Total errors: " + report.getTotalErrors());

// 4. Inspect global errors (index-level issues)
for (String err : report.getGlobalErrors()) {
    System.out.println("GLOBAL: " + err);
}

// 5. Inspect per-sheet results
for (SheetValidationResult sheet : report.getSheets()) {
    System.out.println("Sheet: " + sheet.getSheetName()
        + " | " + sheet.getStatus()
        + " | rows checked: " + sheet.getRowsChecked()
        + " | errors: " + sheet.getErrors().size());

    for (ValidationError error : sheet.getErrors()) {
        System.out.println("  Row " + error.getRowNumber()
            + " | Col: " + error.getColumn()
            + " | Value: " + error.getValue()
            + " | " + error.getMessage());
    }
}

// 6. Grouping summary — available only when status = PASSED
if ("PASSED".equals(report.getStatus())) {
    System.out.println("NODE_NAMES="         + String.join(",", report.getNodeNames()));
    System.out.println("TOTAL_NODES_COUNT="  + report.getTotalNodesCount());
    System.out.println("CHILD_ORDERS="       + String.join(",", report.getChildOrders()));
    System.out.println("CHILD_ORDERS_COUNT=" + report.getChildOrdersCount());
    // Use childOrders to drive per-MOP generation:
    // SBC-1_CR1 → node="SBC-1", crGroup="CR1" → one MOP
    // Each childOrder has its own JSON folder: mop-json/SBC-1_CR1/
}
```

---

## Output Files

Report files are written to the `--output` directory and named:

```
{NODE_TYPE}_{ACTIVITY}_validation-report.json
{NODE_TYPE}_{ACTIVITY}_validation-report.html
{NODE_TYPE}_{ACTIVITY}_validation-report.xlsx
```

Example for `SBC` / `FIXED_LINE_CONFIGURATION`:
```
reports/SBC_FIXED_LINE_CONFIGURATION_validation-report.json
reports/SBC_FIXED_LINE_CONFIGURATION_validation-report.html
reports/SBC_FIXED_LINE_CONFIGURATION_validation-report.xlsx
```

### MOP JSON output (when `--mop-json-dir` is used and validation PASSES)

One subfolder per child order (`<NODE>_<CRGroup>`) is created under `--mop-json-dir`, each
containing a filtered index and per-table JSON files postfixed with `_<NODE>_<CRGroup>`:

```
mop-json/
├── SBC-1_CR1/
│   ├── SBC_FIXED_LINE_CONFIGURATION_index_SBC-1_CR1.json
│   ├── SBC_FIXED_LINE_CONFIGURATION_CRFTargetList_SBC-1_CR1.json
│   └── SBC_FIXED_LINE_CONFIGURATION_<TableName>_SBC-1_CR1.json
├── SBC-1_CR2/
│   ├── SBC_FIXED_LINE_CONFIGURATION_index_SBC-1_CR2.json
│   └── ...
├── SBC-2_CR1/
│   └── ...
└── SBC-3_CR1/
    └── ...
```

Each subfolder:
- Contains **only the rows for that node** (filtered by the `Node` column)
- Is named `<NODE>_<CRGroup>` matching the `childOrders` list in the validation report
- Is passed as the `--json-dir` input to the MOP generator for that specific child order

> If `--mop-json-dir` is omitted, no segregation is performed.
> Segregation only runs when validation PASSES (exit code 0).

### JSON report structure

**When validation FAILS:**

```json
{
  "nodeType": "SBC",
  "activity": "FIXED_LINE_CONFIGURATION",
  "status": "FAILED",
  "totalErrors": 3,
  "globalErrors": [],
  "nodeNames": [],
  "totalNodesCount": 0,
  "childOrders": [],
  "childOrdersCount": 0,
  "sheets": [
    {
      "sheetName": "CRFTargetList",
      "status": "FAILED",
      "rowsChecked": 12,
      "errors": [
        {
          "rowNumber": 5,
          "column": "ID",
          "value": "abc",
          "message": "Value 'abc' is not a valid integer"
        }
      ]
    }
  ]
}
```

**When validation PASSES** — grouping summary is populated:

```json
{
  "nodeType": "SBC",
  "activity": "FIXED_LINE_CONFIGURATION",
  "status": "PASSED",
  "totalErrors": 0,
  "globalErrors": [],
  "nodeNames": ["SBC-1", "SBC-2", "SBC-3"],
  "totalNodesCount": 3,
  "childOrders": ["SBC-1_CR1", "SBC-1_CR2", "SBC-2_CR1", "SBC-3_CR1"],
  "childOrdersCount": 4,
  "sheets": [ ... ]
}
```

### Field descriptions

| Field | Description |
|---|---|
| `status` | `PASSED` if zero errors, `FAILED` otherwise |
| `totalErrors` | Sum of all global errors + all sheet errors |
| `globalErrors` | Index-level issues: missing JSON files, extra JSON files, count mismatch |
| `sheets[].rowsChecked` | Number of data rows validated in this sheet |
| `errors[].rowNumber` | 1-based Excel row number |
| `errors[].column` | Column name as it appears in the CIQ header row |
| `errors[].value` | The actual cell value that failed (null if blank) |
| `errors[].message` | Human-readable description of the violation |

### Grouping summary fields (PASSED only)

These fields are populated only when `status = PASSED` (zero errors). They describe the
Node/CRGroup combinations read from the Index sheet and are used by downstream tools
(e.g. `mop-generator-utility`) to determine how many MOPs to generate.

| Field | Description | Example |
|---|---|---|
| `nodeNames` | Distinct node names, in Index order | `["SBC-1", "SBC-2", "SBC-3"]` |
| `totalNodesCount` | Number of distinct nodes | `3` |
| `childOrders` | Every `{Node}_{CRGroup}` combination — one MOP will be generated per entry | `["SBC-1_CR1", "SBC-1_CR2", "SBC-2_CR1", "SBC-3_CR1"]` |
| `childOrdersCount` | Total number of MOPs to be generated | `4` |

> **Format note:** The separator between node name and CRGroup is **underscore** (`_`) so that
> node names containing hyphens (e.g. `SBC-1`) remain unambiguous.
> `SBC-1_CR1` → node=`SBC-1`, crGroup=`CR1`

**Log output on PASSED:**
```
NODE_NAMES=SBC-1,SBC-2,SBC-3
TOTAL_NODES_COUNT=3
CHILD_ORDERS=SBC-1_CR1,SBC-1_CR2,SBC-2_CR1,SBC-3_CR1
CHILD_ORDERS_COUNT=4
```

---

## Global Checks

These checks run before any per-sheet validation and do not require YAML rules.

### Index sheet completeness (`validateIndexSheets: true`)

- Every table listed in the Index sheet must have a corresponding JSON file.
- Every JSON file present must be listed in the Index sheet.
- A count mismatch summary is added if the totals differ.

### Node ID validation (`validateNodeIds: true`)

- Every `Node` column value in every sheet is checked against the set of node names in the
  `Node_ID` sheet.
- Invalid node names are reported as errors on the offending rows.

Both checks can be disabled independently in the YAML rules file.

---

## Validation Rules YAML

See **[VALIDATION_RULES_MANUAL.md](./VALIDATION_RULES_MANUAL.md)** for the complete reference of
all supported validation rule tags, syntax, and examples.

Rules files follow the naming convention:

```
{NODE_TYPE}_{ACTIVITY}_validation-rules.yaml
```

Example: `SBC_FIXED_LINE_CONFIGURATION_validation-rules.yaml`

---

## Troubleshooting

| Error | Cause | Fix |
|---|---|---|
| `Validation rules file not found` | `--rules` path does not exist | Check the path and filename |
| `JSON file for sheet 'X' not found` | ciq-reader did not produce a file for table X | Re-run ciq-reader; check that table X is present in the CIQ Excel |
| `Table 'X' listed in Index but no JSON file found` | Index lists a table that ciq-reader skipped | Check for sheet name typos in the CIQ Excel |
| `Node 'X' not found in Node_ID sheet` | Node column value doesn't match any entry in Node_ID | Verify node names match exactly between sheets |
| `Value 'X' not in allowed values` | Cell value does not match any allowed value (case-insensitive) | Correct the cell value in the CIQ |
| `Value 'X' is not a valid integer` | Cell expected to be numeric but contains non-numeric text | Correct the cell value in the CIQ |
| `Column 'X' is required but is empty` | A mandatory column has a blank value | Fill in the required cell in the CIQ |
| Allowed values check silently passes `Yes`/`No` as if they were `true`/`false` | YAML parsed `Yes`/`No` as booleans, not strings | Quote the values in the rules YAML: `["Yes", "No"]` — see VALIDATION_RULES_MANUAL.md |
| `Value 'X' not in allowed values` for a numeric cell even though the value matches | Bare numbers in YAML lists are parsed as integers, not strings | Quote numbers in `allowedValues`: `["1", "2"]` instead of `[1, 2]` |
| `childOrders` / `nodeNames` are empty even though CIQ has data | Validation failed — grouping summary is only populated on PASSED | Fix all validation errors first; re-run |
| `childOrders` shows tables under wrong node | Index catalog column (second `Tables` column) was being read — fixed in ciq-reader | Regenerate JSON with the latest ciq-reader build |

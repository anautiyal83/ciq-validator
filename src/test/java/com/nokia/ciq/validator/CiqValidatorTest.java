package com.nokia.ciq.validator;

import com.nokia.ciq.reader.ExcelCiqReader;
import com.nokia.ciq.validator.model.SheetValidationResult;
import com.nokia.ciq.validator.model.ValidationError;
import com.nokia.ciq.validator.model.ValidationReport;
import com.nokia.ciq.validator.report.ReportFormat;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.File;
import java.util.Arrays;

import static org.junit.Assert.*;

public class CiqValidatorTest {

    private static final String CIQ_FILE    = "C:/Users/DELL/Desktop/SBC-Usecase-96FixedLineconfig/96_Fixed line configuration in SBC_CIQ.xlsx";
    private static final String JSON_DIR    = "target/ciq-json";
    private static final String RULES_FILE  = "src/main/resources/SBC_FIXED_LINE_CONFIGURATION_validation-rules.yaml";
    private static final String OUTPUT_DIR  = "target/reports";
    private static final String MOP_JSON_DIR = "target/mop-json";
    private static final String NODE_TYPE   = "SBC";
    private static final String ACTIVITY    = "FIXED_LINE_CONFIGURATION";

    @BeforeClass
    public static void readCiq() throws Exception {
        org.junit.Assume.assumeTrue("CIQ file not found", new File(CIQ_FILE).exists());
        new ExcelCiqReader().read(CIQ_FILE, JSON_DIR, NODE_TYPE, ACTIVITY);
    }

    @Test
    public void testAllFormats() throws Exception {
        ValidationReport report = new CiqValidatorImpl().validate(
                JSON_DIR, NODE_TYPE, ACTIVITY, RULES_FILE, OUTPUT_DIR,
                ReportFormat.parseList("JSON,HTML,MSEXCEL"), MOP_JSON_DIR);

        assertNotNull(report);

        // Verify all three files were created
        assertTrue("JSON report missing",  new File(OUTPUT_DIR, "SBC_FIXED_LINE_CONFIGURATION_validation-report.json").exists());
        assertTrue("HTML report missing",  new File(OUTPUT_DIR, "SBC_FIXED_LINE_CONFIGURATION_validation-report.html").exists());
        assertTrue("Excel report missing", new File(OUTPUT_DIR, "SBC_FIXED_LINE_CONFIGURATION_validation-report.xlsx").exists());

        System.out.println("\n=== Validation Report ===");
        System.out.println("Status:       " + report.getStatus());
        System.out.println("Total errors: " + report.getTotalErrors());

        for (SheetValidationResult s : report.getSheets()) {
            System.out.printf("  %-50s %s (%d rows, %d errors)%n",
                    s.getSheetName(), s.getStatus(), s.getRowsChecked(), s.getErrors().size());
            for (ValidationError e : s.getErrors()) {
                System.out.printf("    Row %-4d %-40s value=%-25s %s%n",
                        e.getRowNumber(), e.getColumn(), e.getValue(), e.getMessage());
            }
        }

        // Grouping summary is populated only on PASSED
        if ("PASSED".equals(report.getStatus())) {
            System.out.println("\n=== Grouping Summary ===");
            System.out.println("NODE_NAMES="          + String.join(",", report.getNodeNames()));
            System.out.println("TOTAL_NODES_COUNT="   + report.getTotalNodesCount());
            System.out.println("CHILD_ORDERS="        + String.join(",", report.getChildOrders()));
            System.out.println("CHILD_ORDERS_COUNT="  + report.getChildOrdersCount());

            assertFalse("NODE_NAMES must not be empty on PASSED", report.getNodeNames().isEmpty());
            assertTrue("TOTAL_NODES_COUNT must match NODE_NAMES size",
                    report.getTotalNodesCount() == report.getNodeNames().size());
            assertFalse("CHILD_ORDERS must not be empty on PASSED", report.getChildOrders().isEmpty());
            assertTrue("CHILD_ORDERS_COUNT must match CHILD_ORDERS size",
                    report.getChildOrdersCount() == report.getChildOrders().size());
            assertTrue("CHILD_ORDERS_COUNT must be >= TOTAL_NODES_COUNT",
                    report.getChildOrdersCount() >= report.getTotalNodesCount());

            // Verify per-child-order folders were created
            System.out.println("\n=== MOP JSON Segregation ===");
            for (String childOrder : report.getChildOrders()) {
                File childDir = new File(MOP_JSON_DIR, childOrder);
                System.out.println("  " + childOrder + " → " + childDir.getAbsolutePath()
                        + (childDir.exists() ? " [OK]" : " [MISSING]"));
                assertTrue("Child-order folder missing: " + childDir, childDir.exists());
            }
        }
    }

    @Test
    public void testFormatParseList() {
        assertEquals(3, ReportFormat.parseList("JSON,HTML,MSEXCEL").size());
        assertEquals(1, ReportFormat.parseList("json").size());          // case-insensitive
        assertEquals(2, ReportFormat.parseList("HTML, MSEXCEL").size()); // whitespace

        try {
            ReportFormat.parseList("XML");
            fail("Should throw for unknown format");
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().contains("XML"));
        }
    }

    @Test
    public void testActionColumnValid() throws Exception {
        ValidationReport report = new CiqValidatorImpl().validate(
                JSON_DIR, NODE_TYPE, ACTIVITY, RULES_FILE, OUTPUT_DIR,
                Arrays.asList(ReportFormat.JSON));

        for (SheetValidationResult s : report.getSheets()) {
            for (ValidationError e : s.getErrors()) {
                if ("Action".equals(e.getColumn())) {
                    fail("Unexpected Action error in " + s.getSheetName()
                            + " row " + e.getRowNumber() + ": " + e.getMessage());
                }
            }
        }
    }
}

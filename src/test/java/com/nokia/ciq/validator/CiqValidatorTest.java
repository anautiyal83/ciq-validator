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

    private static final String CIQ_FILE   = "C:/Users/DELL/Desktop/SBC-Usecase-96FixedLineconfig/96_Fixed line configuration in SBC_CIQ.xlsx";
    private static final String JSON_DIR   = "target/ciq-json";
    private static final String RULES_FILE = "src/main/resources/SBC_FIXED_LINE_CONFIGURATION_validation-rules.yaml";
    private static final String OUTPUT_DIR = "target/reports";
    private static final String NODE_TYPE  = "SBC";
    private static final String ACTIVITY   = "FIXED_LINE_CONFIGURATION";

    @BeforeClass
    public static void readCiq() throws Exception {
        org.junit.Assume.assumeTrue("CIQ file not found", new File(CIQ_FILE).exists());
        new ExcelCiqReader().read(CIQ_FILE, JSON_DIR, NODE_TYPE, ACTIVITY);
    }

    @Test
    public void testAllFormats() throws Exception {
        ValidationReport report = new CiqValidatorImpl().validate(
                JSON_DIR, NODE_TYPE, ACTIVITY, RULES_FILE, OUTPUT_DIR,
                ReportFormat.parseList("JSON,HTML,MSEXCEL"));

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

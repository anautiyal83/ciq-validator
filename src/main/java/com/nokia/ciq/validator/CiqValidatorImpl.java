package com.nokia.ciq.validator;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.nokia.ciq.reader.store.CiqDataStore;
import com.nokia.ciq.reader.store.JsonFileCiqDataStore;
import com.nokia.ciq.validator.config.ValidationRulesConfig;
import com.nokia.ciq.validator.config.ValidationRulesLoader;
import com.nokia.ciq.validator.model.ValidationReport;
import com.nokia.ciq.validator.report.ExcelReportWriter;
import com.nokia.ciq.validator.report.HtmlReportWriter;
import com.nokia.ciq.validator.report.ReportFormat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.List;

/**
 * Default implementation of {@link CiqValidator}.
 */
public class CiqValidatorImpl implements CiqValidator {

    private static final Logger log = LoggerFactory.getLogger(CiqValidatorImpl.class);

    private final ObjectMapper mapper;

    public CiqValidatorImpl() {
        this.mapper = new ObjectMapper();
        this.mapper.enable(SerializationFeature.INDENT_OUTPUT);
    }

    @Override
    public ValidationReport validate(String ciqJsonDir, String nodeType, String activity,
                                     String rulesFilePath, String outputDir,
                                     List<ReportFormat> formats) throws IOException {
        log.info("=== CIQ Validator ===");
        log.info("JSON dir:  {}", ciqJsonDir);
        log.info("Node type: {}, Activity: {}", nodeType, activity);
        log.info("Rules:     {}", rulesFilePath);
        log.info("Formats:   {}", formats);

        // Ensure output directory exists
        File outDir = new File(outputDir);
        if (!outDir.exists()) outDir.mkdirs();

        ValidationRulesConfig rules = new ValidationRulesLoader().load(rulesFilePath);
        CiqDataStore store = new JsonFileCiqDataStore(ciqJsonDir, nodeType, activity);
        ValidationReport report = new CiqValidationEngine(store, rules).validate(nodeType, activity);

        // Write each requested format
        String baseName = nodeType + "_" + activity + "_validation-report";
        for (ReportFormat fmt : formats) {
            String path = new File(outDir, baseName + "." + fmt.extension()).getAbsolutePath();
            switch (fmt) {
                case JSON:
                    mapper.writeValue(new File(path), report);
                    log.info("JSON report:  {}", path);
                    break;
                case HTML:
                    new HtmlReportWriter().write(report, path);
                    log.info("HTML report:  {}", path);
                    break;
                case MSEXCEL:
                    new ExcelReportWriter().write(report, path);
                    log.info("Excel report: {}", path);
                    break;
            }
        }

        return report;
    }
}

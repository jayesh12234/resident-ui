package io.mosip.testrig.residentui.reporting;

import io.cucumber.plugin.ConcurrentEventListener;
import io.cucumber.plugin.event.EventPublisher;
import io.cucumber.plugin.event.PickleStepTestStep;
import io.cucumber.plugin.event.Status;
import io.cucumber.plugin.event.TestCaseFinished;
import io.cucumber.plugin.event.TestCaseStarted;
import io.cucumber.plugin.event.TestRunFinished;
import io.cucumber.plugin.event.TestRunStarted;
import io.cucumber.plugin.event.TestStepFinished;
import io.mosip.testrig.apirig.report.EmailableReport;
import io.mosip.testrig.apirig.testrunner.BaseTestCase;
import io.mosip.testrig.uitestrig.core.UiConfigManager;
import io.mosip.testrig.uitestrig.reporting.UiAutomationReportSupport;
import org.json.JSONArray;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.testng.TestNG;
import org.testng.xml.XmlClass;
import org.testng.xml.XmlSuite;
import org.testng.xml.XmlTest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Records Cucumber scenarios and, when the run finishes, writes the same emailable tree-view
 * HTML that apitest-commons builds for UI suites.
 */
public class ResidentResultCollector implements ConcurrentEventListener {

    private static final Logger logger = LoggerFactory.getLogger(ResidentResultCollector.class);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");
    static final Path RESULTS = Path.of("test-output", "resident-results.json");

    private final ConcurrentHashMap<String, JSONObject> open = new ConcurrentHashMap<>();

    @Override
    public void setEventPublisher(EventPublisher publisher) {
        publisher.registerHandlerFor(TestRunStarted.class, event -> {
            try {
                Files.deleteIfExists(RESULTS);
            } catch (IOException e) {
                logger.warn("Could not clear previous resident results: {}", e.getMessage());
            }
        });
        publisher.registerHandlerFor(TestCaseStarted.class, this::started);
        publisher.registerHandlerFor(TestStepFinished.class, this::stepFinished);
        publisher.registerHandlerFor(TestCaseFinished.class, this::finished);
        publisher.registerHandlerFor(TestRunFinished.class, event -> writeReport());
    }

    private void started(TestCaseStarted event) {
        JSONObject row = new JSONObject();
        row.put("name", event.getTestCase().getName());
        row.put("start", event.getInstant().toEpochMilli());
        row.put("steps", new JSONArray());
        open.put(event.getTestCase().getId().toString(), row);
    }

    private void stepFinished(TestStepFinished event) {
        if (!(event.getTestStep() instanceof PickleStepTestStep step)) {
            return;
        }
        JSONObject row = open.get(event.getTestCase().getId().toString());
        if (row == null) {
            return;
        }
        String when = CLOCK.format(event.getInstant().atZone(ZoneId.systemDefault()));
        String text = step.getStep().getKeyword() + step.getStep().getText();
        synchronized (row) {
            row.getJSONArray("steps").put(when + " " + text.trim());
        }
    }

    private void finished(TestCaseFinished event) {
        JSONObject row = open.remove(event.getTestCase().getId().toString());
        if (row == null) {
            return;
        }
        Status status = event.getResult().getStatus();
        String mapped = status == Status.PASSED ? "PASS" : status == Status.FAILED ? "FAIL" : "SKIP";
        row.put("status", mapped);
        row.put("end", event.getInstant().toEpochMilli());
        String error = event.getResult().getError() == null ? "" : String.valueOf(event.getResult().getError().getMessage());
        row.put("message", error == null ? "" : error);
        append(row);
    }

    private static synchronized void append(JSONObject row) {
        try {
            Files.createDirectories(RESULTS.getParent());
            JSONArray rows = Files.isRegularFile(RESULTS)
                    ? new JSONArray(Files.readString(RESULTS, StandardCharsets.UTF_8))
                    : new JSONArray();
            rows.put(row);
            Files.writeString(RESULTS, rows.toString(2), StandardCharsets.UTF_8);
        } catch (IOException e) {
            logger.error("Could not record scenario {} for the emailable report", row.optString("name"), e);
        }
    }

    private void writeReport() {
        try {
            if (!Files.isRegularFile(RESULTS)) {
                logger.warn("No resident scenario results; emailable report was not written");
                return;
            }
            String endpoint = UiConfigManager.getproperty("apiInternalEndPoint");
            String host = endpoint == null ? "unknown" : endpoint.replaceFirst("^https?://", "").replaceAll("/.*", "");
            BaseTestCase.currentModule = "resident-ui";
            BaseTestCase.environment = host;
            BaseTestCase.testLevel = "ui";
            System.setProperty("emailable.report2.name",
                    "RESIDENT-" + host + "-full-run-" + System.currentTimeMillis() + "-report.html");
            System.setProperty("testng.outpur.dir", "test-output");

            XmlSuite suite = new XmlSuite();
            suite.setName("resident-ui");
            XmlTest test = new XmlTest(suite);
            test.setName("Resident Portal");
            test.setXmlClasses(List.of(new XmlClass(ResidentScenarioReportTest.class)));

            TestNG testng = new TestNG();
            testng.setXmlSuites(List.of(suite));
            testng.setUseDefaultListeners(false);
            testng.setOutputDirectory("test-output");
            testng.addListener(new EmailableReport());
            testng.run();
            adapt();
        } catch (Exception e) {
            logger.error("Emailable report was not written", e);
        }
    }

    private static void adapt() throws IOException {
        Path dir = Path.of("test-output");
        Path report;
        try (Stream<Path> files = Files.list(dir)) {
            report = files.filter(path -> path.getFileName().toString().endsWith(".html"))
                    .filter(path -> path.getFileName().toString().contains("report_T-"))
                    .max(Comparator.comparingLong(path -> path.toFile().lastModified()))
                    .orElse(null);
        }
        if (report == null) {
            return;
        }
        JSONArray rows = new JSONArray(Files.readString(RESULTS, StandardCharsets.UTF_8));
        List<String> order = new ArrayList<>();
        long start = Long.MAX_VALUE;
        long end = 0;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            order.add(row.optString("name"));
            start = Math.min(start, row.optLong("start"));
            end = Math.max(end, row.optLong("end"));
        }
        Long duration = end >= start && start > 0 ? end - start : null;
        UiAutomationReportSupport.adaptReport(report, order, duration);
        String published = report.getFileName().toString().replace("-full-report_", "-report_");
        if (!published.equals(report.getFileName().toString())) {
            Path target = dir.resolve(published);
            Files.move(report, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            logger.info("Resident emailable report: {}", target.toAbsolutePath());
        } else {
            logger.info("Resident emailable report: {}", report.toAbsolutePath());
        }
    }
}

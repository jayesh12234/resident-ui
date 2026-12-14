package io.mosip.testrig.residentui.reporting;

import org.json.JSONArray;
import org.json.JSONObject;
import org.testng.ITestResult;
import org.testng.SkipException;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Listeners;
import org.testng.annotations.Test;

import io.mosip.testrig.uitestrig.reporting.UiAutomationReportSupport;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Replays the Cucumber scenarios as TestNG results so EmailableReport can build the tree-view HTML.
 */
@Listeners(ResidentScenarioReportTest.TimingListener.class)
public class ResidentScenarioReportTest {

    @DataProvider(name = "scenarios")
    public Object[][] scenarios() throws Exception {
        JSONArray results = new JSONArray(Files.readString(ResidentResultCollector.RESULTS, StandardCharsets.UTF_8));
        Object[][] rows = new Object[results.length()][1];
        for (int i = 0; i < results.length(); i++) {
            rows[i][0] = results.getJSONObject(i);
        }
        return rows;
    }

    @Test(dataProvider = "scenarios")
    public void scenario(JSONObject result) {
        JSONArray steps = result.optJSONArray("steps");
        if (steps != null) {
            for (int i = 0; i < steps.length(); i++) {
                String line = steps.optString(i);
                int split = line.indexOf(' ');
                String when = split > 0 ? line.substring(0, split) : "";
                String detail = split > 0 ? line.substring(split + 1) : line;
                String name = when.isEmpty() ? detail : when + " " + detail;
                UiAutomationReportSupport.logStep(i + 1, name, detail, (java.nio.file.Path) null);
            }
        }
        String status = result.optString("status", "PASS");
        String message = result.optString("message", "");
        if ("FAIL".equalsIgnoreCase(status)) {
            throw new AssertionError(message.isEmpty() ? result.optString("name") : message);
        }
        if ("SKIP".equalsIgnoreCase(status)) {
            throw new SkipException(message.isEmpty() ? result.optString("name") : message);
        }
    }

    public static class TimingListener implements org.testng.ITestListener {
        @Override
        public void onTestStart(ITestResult result) {
            apply(result);
        }

        @Override
        public void onTestSuccess(ITestResult result) {
            apply(result);
        }

        @Override
        public void onTestFailure(ITestResult result) {
            apply(result);
        }

        @Override
        public void onTestSkipped(ITestResult result) {
            apply(result);
        }

        private void apply(ITestResult result) {
            if (result.getParameters() == null || result.getParameters().length == 0
                    || !(result.getParameters()[0] instanceof JSONObject row)) {
                return;
            }
            result.setAttribute("TestCaseName", row.optString("name"));
            UiAutomationReportSupport.applyTiming(result, row.optLong("start"), row.optLong("end"));
        }
    }
}

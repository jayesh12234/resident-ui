# Resident Portal UI Automation

Playwright + Cucumber (BDD) UI automation suite for the MOSIP Resident Portal, run through JUnit5's
Platform Suite engine.

The module lives in the `ui-test` folder. The Maven artifactId remains `uitest-resident`.
Version on this branch: `0.9.2-SNAPSHOT`.

Feature files under `src/test/resources/features/` cover:

| Feature file | Coverage |
|---|---|
| `login.feature` | Login with UIN and VID |
| `view-history.feature` | View My History search, service type, status, download |
| `manage-vid.feature` | Perpetual, Temporary, and One-Time VID generate / download / delete |
| `update-my-data.feature` | Name, address, language, email, and in-progress cancellation |
| `share-my-data.feature` | Share basic and all data fields with a partner |
| `get-personalised-card.feature` | Download a personalised card with basic and all fields |
| `verify-email-phone.feature` | Verify email / phone, including invalid VID |
| `get-my-uin.feature` | Get My UIN card download and negative cases |
| `track-requests.feature` | Track a valid and invalid event ID |
| `secure-my-id.feature` | Auth lock toggle for each auth type |
| `get-information.feature` | Search and download registration centers |

`@smoke` marks the primary happy-path scenario in each feature. `@regression` plus a feature tag
(`@login`, `@updateMyData`, and so on) are applied to the whole feature.

## Prerequisites

- JDK 21
- Maven 3.x
- A reachable MOSIP environment:
  - Resident Portal (`baseUrl`, for example `https://resident.<env>.mosip.net`)
  - Internal APIs (`apiInternalEndPoint`, for example `https://api-internal.<env>.mosip.net`)
  - Keycloak (`keycloak-external-url`, for example `https://iam.<env>.mosip.net`)
- Client secrets for ID repository, admin, and testrig
- Outbound access so the OTP listener can read the identity email inbox
- Network on the first local run, so Playwright can download Chromium if it is not already installed

Run every Maven and Docker command from the `ui-test` directory.

## Setup

`src/test/resources/config/resident.properties` is tracked in git with blank / default values.
Fill in the target environment before a local run. Never commit real URLs or secrets back into
this file.

Required keys (the suite fails at startup if any of these is blank):

| Key | Purpose |
|---|---|
| `baseUrl` | Resident Portal URL |
| `apiInternalEndPoint` | MOSIP internal API base URL |
| `keycloak-external-url` | Keycloak / IAM URL |
| `mosip_idrepo_client_secret` | ID repository client secret |
| `mosip_admin_client_secret` | Admin client secret |
| `mosip_testrig_client_secret` | Testrig client secret |

Any of these keys can also be supplied as an environment variable of the same name. Environment
variables override the file.

After filling in local values, keep them out of git status:

```
git update-index --skip-worktree src/test/resources/config/resident.properties
```

Undo with `--no-skip-worktree`.

Other keys that are useful for a local run:

| Key | Default in this module | Meaning |
|---|---|---|
| `headless` | `yes` | `yes` runs Chromium without a visible window |
| `loginlang` | `eng` (from `uitest.properties`) | Portal login language |
| `identityGenManual` | `no` | `no` generates a fresh UIN and VIDs via API at suite start |
| `uin` / `perpetualvid` / `temporaryvid` / `onetimevid` | blank | Used only when `identityGenManual=yes` |
| `externalemail` | set in the file | Login email for a manual identity |
| `scenarioToRun` | blank | Exact scenario names, comma-separated; blank runs every scenario |
| `scenarioStaggerMillis` | `3000` | Delay between parallel workers' first scenario |
| `identitySettleMillis` | `60000` | Wait after a newly generated identity before login |
| `packetUpdateWait` | `5` | Minutes to poll for a pending demographic update to clear |
| `reportOutputDir` | `test-output/` | Report output folder |
| `push-reports-to-s3` | `no` | `yes` uploads the report to S3 / MinIO after the run |

`valueMapping.properties` holds the default identity field values used when generating a UIN
(`fullName`, `dateOfBirth`, `email`, `phone`, location codes, and so on). Keep those values
aligned with the target environment's identity schema.

## Configuration loading

`ResidentConfigManager.init()` loads properties in this order (lowest → highest):

1. `Kernel.properties` (apitest-commons JAR — MOSIP-wide defaults)
2. `uitest.properties` (uitest-commons JAR — UI / browser defaults)
3. `valueMapping.properties` (this module — default identity field values)
4. `resident.properties` (this module — environment-specific overrides)
5. Environment variables

Declare a key in `resident.properties` only when it is absent upstream, blank upstream, or an
intentional override. The file header documents the same rule.

`apiInternalEndPoint` is also copied into the JVM property `env.endpoint` so apitest-commons can
derive `eSignetbaseurl`, `signupBaseUrl`, and `injiCertifyBaseURL`.

## Build

```
mvn clean test-compile
```

Package the self-contained executable jar (`uitest-resident-0.9.2-SNAPSHOT-jar-with-dependencies.jar`):

```
mvn clean package
```

GitHub Actions sets `CI=true` on the generic Maven package job. The `skip-tests-in-ci` profile
activates there and skips live Playwright scenarios during `mvn package`. Local and Docker runs
that supply real config still execute the suite.

## Run the full suite

```
mvn test
```

Surefire picks up only `ResidentTestRunner`. Cucumber then runs every `.feature` file under
`src/test/resources/features/`. Glue and the result collector are configured in
`junit-platform.properties`.

The suite generates (or loads) one shared UIN plus VIDs before scenarios start, then waits
`identitySettleMillis` so MOSIP can finish activating that identity.

## Run a scenario subset

By exact scenario name, case-insensitive, comma-separated:

```
mvn test -DscenarioToRun="Login with VID,Login with UIN"
```

The same value can be set as `scenarioToRun=` in `resident.properties`, or as the environment
variable `scenarioToRun`. A `-DscenarioToRun=...` flag wins if more than one of these is set.

## Run a single feature file from the IDE

Right-click the `.feature` file. The IntelliJ Cucumber plugin reads `cucumber.properties` for
glue. Extent reporting still runs because it is wired through the Cucumber hooks.

## Parallel execution

Cucumber runs 3 workers. Scenarios tagged `@login`, `@updateMyData`, `@verifyContact`, and
`@getMyUin` share one identity, so `junit-platform.properties` serializes those tags against each
other. Other features run in parallel.

## Run in Docker

Build the jar first. The Dockerfile copies `target/*-jar-with-dependencies.jar`.

```
mvn clean package
docker build -t uitest-resident .
docker run -e RESIDENT_CONFIG_PATH=/home/mosip/config/resident.properties \
  -v /path/to/local/resident.properties:/home/mosip/config/resident.properties \
  uitest-resident
```

The container starts the jar with `java -jar` through `entrypoint.sh`. Maven / Surefire is not
used at container start.

On Rancher, config is injected as environment variables from ConfigMaps / Secrets. The
`RESIDENT_CONFIG_PATH` mount is for a local Docker run. `ResidentConfigManager` also reads
`/home/mosip/config/resident.properties` when that file is present.

The packaged `main()` always exits `0`. Use the HTML reports to decide pass / fail.

## Execution results and logs

| Output | Location |
|---|---|
| Extent report | `test-output/ExtentReport.html` (or `reportOutputDir`) |
| Emailable tree-view report | `test-output/RESIDENT-<host>-full-run-<timestamp>-report_T-*_P-*_S-*_F-*.html` |
| Scenario JSON | `test-output/resident-results.json` |
| Automation log | `logs/AutomationLogs.log` |

`push-reports-to-s3=yes` uploads the report to S3 / MinIO after the run.

## Architecture

1. `ResidentTestRunner` is the JUnit5 `@Suite` entry point for `mvn test` and the IDE. Its
   `main()` is the production entry point for `java -jar`.
2. `ResidentHooks` load config, generate or load test identities, stagger the first scenario of
   each worker, start the OTP listener, and write reports.
3. Step classes in `steps/` drive Playwright page objects in `pages/`.

Browser, OTP, auth, and reporting utilities come from `uitest-commons` (and `apitest-commons`).
This module holds Resident Portal config, page objects, and step definitions.

## License

This project is licensed under the terms of [Mozilla Public License 2.0](../LICENSE).

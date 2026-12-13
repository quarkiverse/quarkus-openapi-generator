# Moqu Dev UI Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Turn the Moqu Dev UI page into the three-tab console from the design (Endpoints, Contract, Call log) on top of the embedded WireMock server.

**Architecture:** All logic runs in the deployment class loader, next to the running `MoquWiremockServer`, behind Dev UI build-time JSON-RPC actions (`BuildTimeActionBuildItem`). A plain Java service (`MoquDevUiService`) holds the logic so it is unit-testable against a real WireMock; the processor only registers actions. The front end is Lit: a shell (`qwc-moqu.js`) with a spec selector and `vaadin-tabsheet`, and one web component per tab. Requests from the Endpoints tab go through JSON-RPC (no CORS, and they land in the call log).

**Tech Stack:** Java 21, Quarkus 4.0.1 Dev UI (`quarkus-devui-deployment-spi`, `quarkus-devui-test-spi`), WireMock 3.13.2 standalone (journal + near misses), `java.net.http.HttpClient`, Lit + Vaadin components + `qui-themed-code-block` (editable, YAML mode), JUnit 5 + AssertJ.

**Spec:** `docs/superpowers/specs/2026-12-11-moqu-repositioning-design.md`, section "Dev UI". Mockup approved in the brainstorm (layout A, tabs), refined in `.superpowers/brainstorm/*/content/devui-tabs.html`. Builds on the branch from `docs/superpowers/plans/2026-12-13-moqu-embedded-mock-server.md`.

## Global Constraints

- Dev mode only (`@BuildStep(onlyIf = IsDevelopment.class)`); nothing added to the runtime module or the production classpath.
- JSON-RPC namespace: `quarkus-openapi-generator-moqu-wiremock` (what `MoquDevUITest` already uses).
- Quarkus 4 uses Jackson 3 (`tools.jackson.*`) for Dev UI payloads; return records/lists/maps, never Jackson 2 nodes.
- The Contract tab writes the **source** file: client specs at `MoquSpec.file()`; Moqu-dir specs at `<module dir>/src/main/resources/<resource-dir>/<spec id>` (never `target/`). Saved bytes are exactly the edited text.
- Saving an invalid spec requires explicit confirmation (`force=true`); for client specs the UI warns that the client codegen uses the same file.
- Out of scope: runtime overrides (force status, latency), the REST clients tab, "which client called".
- Copy shown to users is English (Dev UI convention); user-facing text in this plan is exact.
- **No long text in table cells or the header** (user request): show short badges; full messages go in a `title` tooltip or in the tab where they are acted on.
- Commit messages: plain imperative sentence, no prefix, no `Co-Authored-By`.

## Review Focus

- **Spec id with a subfolder** (`billing/invoices.yaml`) as a JSON-RPC parameter: every action resolves it and the Contract tab saves to `src/main/resources/openapi/billing/invoices.yaml`. Test in Task 3.
- **Path traversal in `specId`** (`../../pom.xml`): only ids of discovered specs are accepted; anything else returns an error and writes nothing. Test in Task 3.
- **Send to a path with no stub**: returns the 404 body WireMock produces, and the call shows in the log with its near miss. Test in Task 4.
- **Mock server not running** (`devservices.enabled=false`): every action returns a clear error instead of an NPE; the page shows the disabled message. Test in Task 4.
- **Very long call log**: `getCalls` returns at most the 200 most recent calls, newest first. Test in Task 4.

---

### Task 1: Core — keep the path template on each request

**Files:**
- Modify: `moqu/core/src/main/java/io/quarkiverse/openapi/moqu/model/Request.java`, `OpenAPIMoquImporter.java`
- Test: `moqu/core/src/test/java/io/quarkiverse/openapi/moqu/OpenAPIMoquImporterTest.java`

**Interfaces:**
- Produces: `record Request(String url, String httpMethod, String exampleName, Header accept, Collection<Parameter> parameters, String path)` where `path` is the OpenAPI template (`/users/{id}`); keep a 5-argument constructor delegating with `path = url` so existing callers compile.

- [ ] **Step 1: Failing test** `shouldKeepThePathTemplate`: parse `wiremock/one_example_in_the_same_path.yml`; assert `request().url()` is `/users/1` and `request().path()` is `/users/{id}`.
- [ ] **Step 2: Run** `mvn -q -o -pl moqu/core test -Dtest=OpenAPIMoquImporterTest` → compile failure (`path()` missing).
- [ ] **Step 3: Implement** — pass the path key of the operation into every `new Request(...)` in the importer.
- [ ] **Step 4: Run** `mvn -q -o -pl moqu/core install` → all core tests pass.
- [ ] **Step 5: Commit** `Keep the OpenAPI path template on Moqu requests`

---

### Task 2: Deployment — stubs carry operation, example and a readable name

**Files:**
- Modify: `moqu/deployment/src/main/java/io/quarkiverse/openapi/generator/moqu/deployment/MoquMappings.java`
- Test: `moqu/deployment/src/test/java/io/quarkiverse/openapi/generator/moqu/deployment/MoquMappingsTest.java`

**Interfaces:**
- Produces: each `StubMapping` has
  - metadata `moqu-spec` = config key (unchanged), `moqu-example` = example name, `moqu-operation` = `"GET /users/{id}"`;
  - name `"GET /users/{id} · john"` (`StubMapping.setName`).
  - Constants `MoquMappings.EXAMPLE_METADATA_KEY = "moqu-example"`, `OPERATION_METADATA_KEY = "moqu-operation"`.

- [ ] **Step 1: Failing test** `stubsCarryOperationExampleAndName`: map `moqu/users.yaml` (test resource) parsed by `OpenAPIMoquImporter` with key `users_yaml`; assert one stub with name `GET /users/{id} · john` and metadata `{moqu-spec: users_yaml, moqu-example: john, moqu-operation: GET /users/{id}}`.
- [ ] **Step 2: Run** `mvn -q -o -pl moqu/deployment test -Dtest=MoquMappingsTest` → FAIL (no name/metadata).
- [ ] **Step 3: Implement** in `toStubMapping` (it needs the core `Request`, so map from `RequestResponsePair` directly instead of going through `WiremockMapper`, or extend `WiremockMapping` with the request; pick the smaller change).
- [ ] **Step 4: Run** `mvn -q -o -pl moqu/deployment test` → PASS (existing `MoquMockServerTest` still green).
- [ ] **Step 5: Commit** `Name Moqu stubs after their operation and example`

---

### Task 3: Deployment — Dev UI service: endpoints, mappings, contract

**Files:**
- Create: `moqu/deployment/src/main/java/io/quarkiverse/openapi/generator/moqu/deployment/MoquDevUiService.java`
- Modify: `MoquWiremockServer.java` (expose `List<StubMapping> stubsOf(String configKey)`)
- Test: `moqu/deployment/src/test/java/io/quarkiverse/openapi/generator/moqu/deployment/MoquDevUiServiceTest.java` (plain JUnit, `@TempDir` module dir, a real `MoquWiremockServer` started on a dynamic port in `@BeforeEach`, closed in `@AfterEach`)

**Interfaces:**
- Consumes: `MoquBuildItem`, `MoquSpec`, `MoquWiremockServer`, `MoquMappings` metadata (Task 2), `Request.path()` (Task 1).
- Produces:

```java
public final class MoquDevUiService {
    public MoquDevUiService(List<MoquBuildItem> specs, Supplier<MoquWiremockServer> server, Path moduleDir, String resourceDir);

    public record Example(String name, String method, String url, int status) {}           // url includes "/<config-key>"
    public record Endpoint(String method, String path, List<Example> examples, String problem) {} // problem = warning reason or null
    public List<Endpoint> endpoints(String specId);        // sorted by path, then method (GET, POST, PUT, PATCH, DELETE, others)
    public String mappingsJson(String specId);             // {"mappings":[...]} of that spec's stubs, WireMock JSON

    public record Source(String path, String content, boolean usedByClient) {}             // path relative to module dir
    public record Validation(boolean valid, String error) {}                               // error = MoquParseException message
    public Source source(String specId);
    public Validation validate(String content);
    public Validation save(String specId, String content, boolean force);                 // writes only if valid or force
}
```

  - Unknown `specId` → `IllegalArgumentException("Unknown spec: " + specId)`; ids are matched against `MoquSpec.id()` exactly (this is the traversal guard).
  - `endpoints` lists operations with stubs from `Moqu.getRequestResponsePairs()` (grouped by `httpMethod` + `path`) and operations without stubs from `Moqu.getWarnings()` entries that have method and path (`examples` empty, `problem` = reason).
  - `save` writes with `Files.writeString`, then calls `RuntimeUpdatesProcessor.INSTANCE.doScan(true)` when `INSTANCE` is not null (so the mock reloads without waiting for an app request).

- [ ] **Step 1: Failing tests**
  - `endpointsGroupExamplesByOperation` — an inline spec `users.yaml` (config key `users_yaml`) with `john` (1 → 200) and `ghost` (99 → 404) examples on `GET /users/{id}` plus `PUT /users/{id}` without examples → `[Endpoint(GET,/users/{id},[Example(john,GET,/users_yaml/users/1,200), Example(ghost,GET,/users_yaml/users/99,404)],null), Endpoint(PUT,/users/{id},[],"no examples")]`.
  - `mappingsJsonContainsOnlyThatSpecsStubs` — two specs loaded into the server; JSON for one has 1 mapping whose `name` is `GET /users/{id} · john`.
  - `sourceOfMoquDirSpecPointsToSrcMainResources` — spec id `billing/invoices.yaml`, origin MOQU → `Source("src/main/resources/openapi/billing/invoices.yaml", <content>, false)`.
  - `sourceOfClientSpecIsItsFileAndUsedByClient` → `usedByClient == true`.
  - `saveRejectsInvalidContentUnlessForced` — invalid YAML, `force=false` → `Validation(false, msg)` and file unchanged; `force=true` → file content equals the text.
  - `saveWritesValidContentVerbatim` — content with a comment line `# keep me` is saved byte-for-byte.
  - `unknownSpecIdIsRejected` — `source("../../pom.xml")` throws `IllegalArgumentException("Unknown spec: ../../pom.xml")`; no file is written by `save` with the same id.
- [ ] **Step 2: Run** `mvn -q -o -pl moqu/deployment test -Dtest=MoquDevUiServiceTest` → compile failure.
- [ ] **Step 3: Implement** `MoquDevUiService`; for `mappingsJson` use `com.github.tomakehurst.wiremock.common.Json.write(Map.of("mappings", stubs))`.
- [ ] **Step 4: Run** `mvn -q -o -pl moqu/deployment test` → PASS.
- [ ] **Step 5: Commit** `Add the Moqu Dev UI service for endpoints, mappings and the contract`

---

### Task 4: Deployment — send requests and the call log

**Files:**
- Modify: `MoquDevUiService.java`, `MoquWiremockServer.java` (expose `List<ServeEvent> serveEvents()`, `List<NearMiss> nearMissesFor(LoggedRequest)`, `void resetRequests()`)
- Test: `MoquDevUiServiceTest.java`

**Interfaces:**
- Produces (in `MoquDevUiService`):

```java
public record Response(int status, Map<String, String> headers, String body, long millis) {}
public Response send(String method, String url);             // url relative to the mock base, e.g. "/users_yaml/users/1"

public record Mismatch(String attribute, String expected, String actual) {}
public record NearMiss(String stub, List<Mismatch> mismatches) {}
public record Call(String time, String method, String url, int status, String spec, String example, NearMiss nearMiss) {}
public List<Call> calls();                                   // newest first, at most 200
public void clearCalls();
```

  - `time` is `HH:mm:ss` local time of the request.
  - Matched calls: `spec` and `example` from the stub metadata; `nearMiss` null.
  - Unmatched calls: `spec`/`example` null; `nearMiss` = closest stub (first of `findNearMissesFor`) with its name and the `DiffLine`s where `isForNonMatch()` (attribute = `getRequestAttribute()`, expected = `getPrintedPatternValue()`, actual = `String.valueOf(getActual())`); null if WireMock finds none.
  - Server not running → every method throws `IllegalStateException("The Moqu mock server is not running")`.

- [ ] **Step 1: Failing tests**
  - `sendReturnsTheStubbedResponse` — `send("GET", "/users_yaml/users/1")` → status 200, `headers.get("Content-Type")` = `application/json`, body contains `Alice`.
  - `unmatchedCallShowsItsNearMiss` — `send("GET", "/users_yaml/users/7")` → 404; `calls().get(0)` has `status` 404, `nearMiss.stub` = `GET /users/{id} · john`, a mismatch with attribute containing `URL` / `path`, expected `/users_yaml/users/1`, actual `/users_yaml/users/7`.
  - `matchedCallNamesSpecAndExample` — after a 200, `calls().get(0)` has `spec` `users_yaml`, `example` `john`.
  - `callsAreNewestFirstAndCappedAt200` — 205 sends → 200 calls, first is the last sent.
  - `clearCallsEmptiesTheLog`.
  - `actionsFailClearlyWhenServerIsNotRunning` — service built with `() -> null` → `IllegalStateException` with the exact message.
- [ ] **Step 2: Run** `mvn -q -o -pl moqu/deployment test -Dtest=MoquDevUiServiceTest` → FAIL.
- [ ] **Step 3: Implement** with `java.net.http.HttpClient` (timeout 10 s, no redirects) against `server.baseUrl() + url`.
- [ ] **Step 4: Run** `mvn -q -o -pl moqu/deployment test` → PASS.
- [ ] **Step 5: Commit** `Send requests and show the call log with near misses in the Moqu Dev UI service`

---

### Task 5: Deployment — JSON-RPC actions

**Files:**
- Modify: `moqu/deployment/src/main/java/io/quarkiverse/openapi/generator/devui/MoquWiremockDevUIProcessor.java`
- Test: `moqu/deployment/src/test/java/io/quarkiverse/openapi/generator/moqu/deployment/MoquDevUITest.java` (extend; `DevUIJsonRPCTest`, free app port as today)

**Interfaces:**
- Consumes: `MoquDevUiService` (Tasks 3–4), `MoquStatus` (existing), `CurateOutcomeBuildItem` for the module dir (same lookup as `MoquProjectProcessor.clientRoots`).
- Produces JSON-RPC methods (params are strings; booleans as `"true"`/`"false"`):

| Method | Params | Returns |
|---|---|---|
| `getStatus` | — | `MoquStatus.Snapshot`, whose `SpecRow` gains `String clientState` (the `MoquClientWiring.Reason` name, or `null` for specs without a generated client) next to the existing full `client` message |
| `getEndpoints` | `specId` | `List<Endpoint>` |
| `send` | `method`, `url` | `Response` |
| `getMappings` | `specId` | `String` (JSON) |
| `getSource` | `specId` | `Source` |
| `validate` | `content` | `Validation` |
| `save` | `specId`, `content`, `force` | `Validation` |
| `getCalls` | — | `List<Call>` |
| `clearCalls` | — | `Boolean.TRUE` |

  Register each with `actionBuilder().methodName(..).description(..).parameter(name, String.class, description, true).function(params -> ...)`.

- [ ] **Step 0: Failing test** in `MoquStatusTest`: `snapshotCarriesTheClientStateForBadges` — the client spec row has `clientState` `WIRED`, the Moqu-dir row has `null`. Then add the field.
- [ ] **Step 1: Failing tests** in `MoquDevUITest`: `endpointsAreServedOverJsonRpc` (`getEndpoints` with `specId=users.yaml` → one endpoint `GET /users/{id}`), `sendAndCallsOverJsonRpc` (`send GET /users_yaml/users/1` → 200, then `getCalls` first item `example` = `john`), `sourceOverJsonRpc` (`getSource` → `path` ends with `openapi/users.yaml`).
- [ ] **Step 2: Run** `mvn -q -o -pl moqu/deployment test -Dtest=MoquDevUITest` → FAIL (methods missing).
- [ ] **Step 3: Implement** the registrations.
- [ ] **Step 4: Run** `mvn -q -o -pl moqu/deployment test` → PASS.
- [ ] **Step 5: Commit** `Expose the Moqu Dev UI actions over JSON-RPC`

---

### Task 6: Front end — shell and the three tabs, docs

**Files:**
- Modify: `moqu/deployment/src/main/resources/dev-ui/qwc-moqu.js` (shell)
- Create: `moqu/deployment/src/main/resources/dev-ui/qwc-moqu-endpoints.js`, `qwc-moqu-contract.js`, `qwc-moqu-log.js`
- Modify: `docs/modules/ROOT/pages/moqu.adoc` ("Dev mode" section: describe the three tabs)

**Interfaces:**
- Badges (shared helper `moqu-badges.js`, Lumo `theme="badge"` spans), label by `clientState`: `WIRED` → `mock` (success), `USER_URL` → `own URL` (contrast), `NO_STUBS` → `no examples` (warning), `PARSE_ERROR` → `load error` (error), `DISABLED` → `disabled` (contrast), `null` → `no client` (contrast). Each badge has `title` = the full `client` message. Problems badge: `error` (error) when `error` is set, else `<n> warning(s)` (warning) when warnings exist, else nothing; `title` = the error or the warnings joined by new lines.
- Shell: loads `getStatus`; header = `<vaadin-select>` of spec ids (each item: id + client badge + problems badge), the selected spec's mock URL, and its client badge — no message text in the header; `<vaadin-tabsheet>` with tabs `Endpoints`, `Contract`, `Call log`; passes `specId`, `baseUrl` and `jsonRpc` to the tab components as properties. Shows `Mock server not running. Set quarkus.openapi-generator.moqu.devservices.enabled=true to start it.` when `url` is null.
- Endpoints (`qwc-moqu-endpoints`): left list of operations, each example as a selectable row with its status badge; operations with `problem` show `⚠ <reason>` and the line `Add an example in the Contract tab to create a stub.`; right panel: method + editable path field prefilled with the example URL, `Send` button, response (status badge, `<millis> ms`, Content-Type, body in `qui-themed-code-block` mode `json`), buttons `Copy curl` (`curl -i -X <METHOD> '<baseUrl><url>'` to clipboard + notifier `Copied`), `View WireMock mapping` (dialog with `getMappings`), `Download mappings` (Blob download `<config-key>-wiremock-mappings.json`).
- Contract (`qwc-moqu-contract`): file path line; for `usedByClient` add `Also used to generate the REST client.`; `qui-themed-code-block` `editable` mode `yaml` (json for `.json`); buttons `Validate`, `Save`, `Discard`; on invalid save show the error and a `Save anyway` button that calls `save` with `force=true`; notifier `Saved. The mock reloads in a moment.` on success.
- Call log (`qwc-moqu-log`): `vaadin-grid` columns `Time`, `Request`, `Status`, `Answered by` (`<spec> · <example>` or `No stub · closest: <stub>`); rows with a near miss expand (grid details renderer) to list `✓`/`✕` lines `<attribute>: expected <expected>, got <actual>`; filter `This spec` / `All specs`; `Clear` button; polls `getCalls` every 2 s while the tab is visible (stop in `disconnectedCallback`).

- [ ] **Step 1: Build** `mvn -q -o -pl moqu/runtime,moqu/deployment install` → PASS (no Java changes expected).
- [ ] **Step 2: Manual check** in `moqu/integration-tests/client-wiring` with `mvn quarkus:dev` → open `http://localhost:8080/q/dev-ui` → Moqu Wiremock. Confirm each item and note failures as fixes:
  1. Spec selector lists `users-api.yaml`, `no-examples.yaml`, `configured.yaml`; header shows URL and client status.
  2. Endpoints: `john` → Send → 200 with John Doe; `ghost` → 404; Copy curl pastes a working command; mapping dialog shows the stub; download saves the file.
  3. `no-examples.yaml` shows `GET /ping` with `⚠ no examples`.
  4. Contract: add an example `jane: {value: 2}` with a matching response example → Validate OK → Save → Endpoints shows `jane` after reload; break the YAML → Validate shows the line/column error → Save asks to confirm.
  5. Call log: the sends above appear newest first; the 404 for `/users/7` (edit the path field) expands to the URL mismatch; Clear empties it.
  6. Light and dark theme are both readable.
- [ ] **Step 3: Docs** — rewrite the Dev UI paragraph in `moqu.adoc` to describe the three tabs (actionable wording only).
- [ ] **Step 4: Commit** `Add the Endpoints, Contract and Call log tabs to the Moqu Dev UI`

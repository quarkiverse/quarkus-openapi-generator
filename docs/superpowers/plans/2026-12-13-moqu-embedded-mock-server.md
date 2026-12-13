# Moqu embedded mock server Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make Moqu serve the OpenAPI examples as a live WireMock mock in dev and test, and point generated REST clients at it when the user has not set a URL.

**Architecture:** WireMock (`wiremock-standalone`) runs in the **deployment** classloader as a Quarkus *owned dev service* (`DevServicesResultBuildItem.owned()` + `Startable`): no container, started for dev mode and `@QuarkusTest`, reused across hot reloads, never on the production classpath. Each spec is served under the path prefix `/<config-key>`, and the dev service injects `quarkus.rest-client.<config-key>.url` for wired clients. `moqu/core` keeps parsing OpenAPI into `Moqu` and mapping it to WireMock mappings; it gets the blocking fixes and a structured error/warning model.

**Tech Stack:** Java 21, Quarkus 4.0.1 (deployment API), WireMock 3.13.2 (`org.wiremock:wiremock-standalone`), swagger-parser v3, JUnit 5 + AssertJ, `QuarkusUnitTest` / `QuarkusDevModeTest`, RestAssured.

**Spec:** `docs/superpowers/specs/2026-12-11-moqu-repositioning-design.md` (Portuguese). This plan covers the "mock serves" deliverable: blocking fixes, spec sources, embedded server, client wiring, hot reload and error tolerance. The Dev UI tabs (Endpoints, Contract, Call log) and the REST clients tab are separate follow-up plans; this plan only keeps the existing Dev UI page working with the new data.

## Global Constraints

- Quarkus 4.0.1, Java release 21 (root `pom.xml`).
- No container, no Docker, no Testcontainers.
- No WireMock class may be on the runtime (production) classpath: `wiremock-standalone` is a dependency of `moqu/deployment` only.
- Moqu acts only in dev and test launch modes; nothing runs in `prod`.
- Configuration lives under `quarkus.openapi-generator.moqu.*`, kebab-case (layout from #1839).
- Default client config key = `StringUtil.replaceNonAlphanumericByUnderscores(<path relative to the openapi dir>)`, e.g. `users-api.yaml` → `users_api_yaml`, `sub/users-api.yaml` → `sub_users_api_yaml` (correction to the design, which said `users-api_yaml`); overridden by `quarkus.openapi-generator.client.spec.<sanitized>.config-key`, sanitized with `[^a-zA-Z0-9\-_]` → `_`.
- **Any user-set URL wins:** if `quarkus.rest-client.<key>.url` or `quarkus.rest-client.<key>.uri` is present in config for the active profile (with or without a profile prefix), Moqu does not inject a URL for that client.
- A spec that produces zero stubs is never wired.
- Moqu must not depend on the client modules (`client/*`); it reads the client's configuration by property name.
- Log messages about a spec never include the spec content; at most the spec id plus up to 3 parser messages.
- Commit messages: plain imperative sentence, no Conventional Commits prefix, no `Co-Authored-By` trailer.
- The extension stays `status: preview`; the old `/q/moqu/<ext>/<name>/wiremock-mappings.json` route is removed.

## Review Focus

- **Spec without `paths` or with an empty `paths:`**: expect zero stubs and a warning, not `IllegalArgumentException` (today `getRequestResponsePairs` throws on null paths). Test in Task 2.
- **Two specs whose operations share a path** (`/users/{id}` in both): each must answer under its own prefix, never cross over. Test in Task 4.
- **User sets `quarkus.rest-client.<key>.url` without profile in `application.properties`**: the client keeps that URL in dev and test, and Moqu logs the opt-in line. Test in Task 7.
- **Spec edited into invalid YAML during dev mode**: the app keeps running and the mock keeps answering with the last valid mappings. Test in Task 6.
- **Response example whose value is a JSON object written as YAML map (not a string)**: body is that object serialized as JSON with `Content-Type: application/json`. Test in Task 1.

---

### Task 0: Spike — embedded WireMock as an owned dev service (throwaway)

Prove the architecture before building on it. Work on a throwaway branch `spike/moqu-embedded-wiremock`; nothing from it is merged. Only the findings note is kept.

**Files:**
- Throwaway: `moqu/deployment/pom.xml` (add `org.wiremock:wiremock-standalone:${version.org.wiremock}`), a throwaway `SpikeWiremockProcessor` in `moqu/deployment`, throwaway tests in `moqu/deployment/src/test`.
- Keep: `docs/superpowers/plans/2026-12-13-moqu-spike-findings.md`

- [ ] **Step 1: Create the spike branch** — `git switch -c spike/moqu-embedded-wiremock`.
- [ ] **Step 2: Write a build step** that, in non-normal launch modes, produces `DevServicesResultBuildItem.owned().feature("moqu-wiremock").serviceName("moqu").startable(() -> new SpikeServer())` where `SpikeServer implements Startable` wraps `new WireMockServer(options().dynamicPort())`, registers one stub `GET /hello → 200 "hi"`, and exposes config `quarkus.rest-client.spike.url=http://localhost:<port>` (use `configProvider` if the port is only known after start).
- [ ] **Step 3: Verify each question with a test and record the answer** in the findings note:
  1. `QuarkusUnitTest`: the app can `GET <injected url>/hello` and receives `hi`.
  2. `QuarkusDevModeTest`: after `modifyResourceFile(...)` triggers a reload, the same WireMock instance (same port) is still up; the stub set can be replaced from the build step on reload (how: static holder, `postStartAction`, or service reuse by `serviceConfig`).
  3. With `quarkus.rest-client.spike.url=http://user` in `application.properties`, which value does the app see? Record whether dev-service config overrides user config. (If it overrides, the plan's `isPropertyPresent` guard in Task 5 is mandatory; if not, it is still kept.)
  4. Does injecting `quarkus.openapi-generator.moqu.url` (not declared in any `@ConfigMapping`) produce an "unrecognized configuration key" warning? If yes, declare it (Task 4 adds it to a runtime `MoquRuntimeConfig`).
  5. `mvn -pl moqu/runtime dependency:tree`: no `org.wiremock` artifact.
  6. Startup time added by WireMock (log timestamps) and any Jetty/Jackson classloading error.
- [ ] **Step 4: Gate.** If questions 1, 2 or 5 fail, stop and report to the human partner: the design's option B needs revisiting. Otherwise commit only the findings note to `moqu-repositioning`, adjust Tasks 4–6 to the mechanism found in question 2, and delete the spike branch.

```bash
git switch moqu-repositioning
git add docs/superpowers/plans/2026-12-13-moqu-spike-findings.md
git commit -m "Record Moqu embedded WireMock spike findings"
git branch -D spike/moqu-embedded-wiremock
```

---

### Task 1: Core — blocking mapping fixes

**Files:**
- Modify: `moqu/core/src/main/java/io/quarkiverse/openapi/moqu/OpenAPIMoquImporter.java`
- Modify: `moqu/core/src/main/java/io/quarkiverse/openapi/moqu/wiremock/mapper/WiremockMapper.java`
- Create fixtures: `moqu/core/src/test/resources/wiremock/no_content_response.yml`, `default_response.yml`, `object_example_value.yml`, `array_example_value.yml`
- Test: `moqu/core/src/test/java/io/quarkiverse/openapi/moqu/OpenAPIMoquImporterTest.java`, `.../wiremock/mapper/WiremockMapperTest.java`

**Interfaces:**
- Produces: `Response.headers()` now always contains `Header("Content-Type", List.of(<media type key>))` when the response has content; `WiremockMapper.map` copies it to `WiremockResponse.headers` as `"Content-Type" -> "<media type>"` (single value as `String`, not a list).

- [ ] **Step 1: Write the failing tests**

```java
@Test void shouldCreateStubWithoutBodyForResponseWithoutContent() {
    // no_content_response.yml: DELETE /users/{id}, path example "john: 1", response "204" with description only
    Moqu moqu = sut.parse(readContentFromFile("wiremock/no_content_response.yml"));
    assertThat(moqu.getRequestResponsePairs()).singleElement().satisfies(p -> {
        assertThat(p.request().url()).isEqualTo("/users/1");
        assertThat(p.response().statusCode()).isEqualTo(204);
        assertThat(p.response().content()).isNull();
    });
}

@Test void shouldIgnoreDefaultResponseAndKeepTheOthers() {
    // default_response.yml: GET /users/{id} with "200" (example john) and "default" (example john)
    Moqu moqu = sut.parse(readContentFromFile("wiremock/default_response.yml"));
    assertThat(moqu.getRequestResponsePairs()).singleElement()
            .satisfies(p -> assertThat(p.response().statusCode()).isEqualTo(200));
}

@Test void shouldSerializeObjectExampleValueAsJson() {
    // object_example_value.yml: example john value is a YAML map {id: 1, name: John}
    Moqu moqu = sut.parse(readContentFromFile("wiremock/object_example_value.yml"));
    RequestResponsePair p = moqu.getRequestResponsePairs().get(0);
    ObjectMapper om = ObjectMapperFactory.getInstance();
    assertThat(om.readTree(p.response().content())).isEqualTo(om.readTree("{\"id\":1,\"name\":\"John\"}"));
    assertThat(p.response().headers()).contains(new Header("Content-Type", List.of("application/json")));
}

@Test void shouldSerializeArrayExampleValueAsJson() {
    // array_example_value.yml: GET /users, response 200 example "all" value [{id: 1}, {id: 2}]
    // assert content parses to a 2-element JSON array
}
```

In `WiremockMapperTest`: `shouldMapContentTypeHeader` asserts `mapping.response().headers()` equals `Map.of("Content-Type", "application/json")`, and `shouldMapResponseWithoutBody` asserts `body` is `null` for the 204 pair.

- [ ] **Step 2: Run to verify they fail** — `mvn -q -pl moqu/core test -Dtest=OpenAPIMoquImporterTest,WiremockMapperTest`. Expected: NPE (204), `IllegalArgumentException: Invalid status code: default`, `Object is not a String`.
- [ ] **Step 3: Implement.** In `OpenAPIMoquImporter`: skip a response whose key is not a 3-digit integer (`default`, `2XX`) and record a warning (Task 2 adds the warning list; until then, skip silently); treat `apiResponse.getContent() == null` as one response with `content == null` paired with the path examples of the operation (one pair per path example name; if the operation has no path examples, no pair); in `resolveContent(Object)`, serialize any non-`String` value with `ObjectMapperFactory.getInstance().writeValueAsString(value)` (covers `Integer`, `Map`, `List`, `JsonNode`). Add the `Content-Type` header to `Response.headers` from the media type key. In `WiremockMapper`, map each `Header` to `name -> value.get(0)` when it has one value.
- [ ] **Step 4: Run all core tests** — `mvn -q -pl moqu/core test`. Expected: PASS, including existing tests.
- [ ] **Step 5: Commit** — `git commit -m "Fix Moqu mapping for empty, default, and structured example responses"`

---

### Task 2: Core — parse result with errors and warnings

**Files:**
- Create: `moqu/core/src/main/java/io/quarkiverse/openapi/moqu/MoquParseException.java`
- Create: `moqu/core/src/main/java/io/quarkiverse/openapi/moqu/MoquWarning.java`
- Modify: `Moqu.java`, `OpenAPIMoquImporter.java`
- Test: `OpenAPIMoquImporterTest.java`

**Interfaces:**
- Produces:
  - `public class MoquParseException extends IllegalArgumentException { public MoquParseException(String summary, List<String> parserMessages); public List<String> parserMessages(); }` — `getMessage()` is `summary` plus at most the first 3 parser messages joined by `"; "`, never the spec content.
  - `public record MoquWarning(String method, String path, String reason) {}` — `reason` is one of the constants `NO_EXAMPLES = "no examples"`, `NON_NUMERIC_STATUS = "non-numeric status code ignored: %s"`, `NO_PATHS = "spec has no paths"`, `UNMATCHED_EXAMPLE = "response example '%s' has no matching path parameter example"`.
  - `Moqu.getWarnings(): List<MoquWarning>` (unmodifiable) and constructor `Moqu(List<RequestResponsePair>, List<MoquWarning>)`; keep `Moqu(List<RequestResponsePair>)` delegating with an empty list.

- [ ] **Step 1: Write the failing tests**

```java
@Test void shouldNotIncludeSpecContentInParseError() {
    String content = "openapi: 3.0.3\ninfo:\n  version: SECRET-MARKER\n";
    assertThatThrownBy(() -> sut.parse(content))
            .isInstanceOf(MoquParseException.class)
            .message().doesNotContain("SECRET-MARKER");
}

@Test void shouldWarnInsteadOfFailingWhenSpecHasNoPaths() {
    Moqu moqu = sut.parse("openapi: 3.0.3\ninfo:\n  title: t\n  version: 1\npaths: {}\n");
    assertThat(moqu.getRequestResponsePairs()).isEmpty();
    assertThat(moqu.getWarnings()).extracting(MoquWarning::reason).containsExactly(MoquWarning.NO_PATHS);
}

@Test void shouldWarnForOperationWithoutExamples() {
    // inline spec: PUT /users/{id} with a 200 response and schema, no examples
    assertThat(moqu.getWarnings()).containsExactly(new MoquWarning("PUT", "/users/{id}", MoquWarning.NO_EXAMPLES));
}

@Test void shouldWarnForDefaultResponse() {
    // default_response.yml from Task 1
    assertThat(moqu.getWarnings()).extracting(MoquWarning::reason)
            .contains(MoquWarning.NON_NUMERIC_STATUS.formatted("default"));
}
```

Note: the existing `shouldThrowsExceptionWhenTheOpenAPIIsInvalid` stays green because `MoquParseException` extends `IllegalArgumentException`. A spec missing `paths` entirely (`openapi.getPaths() == null`) also yields the `NO_PATHS` warning.

- [ ] **Step 2: Run to verify they fail** — `mvn -q -pl moqu/core test -Dtest=OpenAPIMoquImporterTest`.
- [ ] **Step 3: Implement** — throw `MoquParseException("Cannot parse OpenAPI v3 spec", swaggerParseResult.getMessages())` when `getOpenAPI()` is null; collect warnings while iterating operations (an operation yielding no pair gets `NO_EXAMPLES`, unless a more specific warning was recorded for it).
- [ ] **Step 4: Run all core tests** — `mvn -q -pl moqu/core test`. Expected: PASS.
- [ ] **Step 5: Commit** — `git commit -m "Report Moqu parse errors without spec content and collect warnings"`

---

### Task 3: Deployment — spec discovery from client and Moqu directories

**Files:**
- Create: `moqu/deployment/src/main/java/io/quarkiverse/openapi/generator/moqu/deployment/MoquSpec.java`
- Create: `moqu/deployment/src/main/java/io/quarkiverse/openapi/generator/moqu/deployment/MoquSpecDiscovery.java`
- Modify: `moqu/deployment/src/main/java/io/quarkiverse/openapi/generator/MoquProjectProcessor.java` (replace the filename-keyed map), `items/MoquProjectBuildItem.java` (hold `List<MoquSpec>`)
- Modify: `moqu/runtime/src/main/java/io/quarkiverse/openapi/generator/moqu/MoquConfig.java`
- Test: `moqu/deployment/src/test/java/io/quarkiverse/openapi/generator/moqu/deployment/MoquSpecDiscoveryTest.java` (plain JUnit, temp dirs)

**Interfaces:**
- Produces:
  - `public record MoquSpec(String id, String configKey, Origin origin, Path file, String content) { public enum Origin { CLIENT, MOQU } }` — `id` = path relative to the scanned root with `/` separators (e.g. `sub/users-api.yaml`); `configKey` per Global Constraints for `CLIENT`, and `replaceNonAlphanumericByUnderscores(id)` for `MOQU`.
  - `public final class MoquSpecDiscovery { public MoquSpecDiscovery(Function<String, Optional<String>> config); public List<MoquSpec> discover(List<Path> clientRoots, List<Path> moquRoots); }` — `config` looks up a property value (in production wiring: `ConfigProvider.getConfig()::getOptionalValue`).
  - `MoquConfig` additions (build time): `@WithDefault("true") boolean devservicesEnabled()` named `devservices.enabled`; `Optional<Integer> devservicesPort()` named `devservices.port`; `@WithDefault("true") boolean wireClients()` named `wire-clients`; `Map<String, SpecConfig> spec()` where `SpecConfig { @WithDefault("true") boolean wireClient(); }` keyed by config key, i.e. `quarkus.openapi-generator.moqu.spec."<config-key>".wire-client`.

- [ ] **Step 1: Write the failing tests**

```java
@Test void sameFileNameInDifferentFoldersYieldsTwoSpecs()  // a/users.yaml and b/users.yaml → ids "a/users.yaml","b/users.yaml", keys "a_users_yaml","b_users_yaml"
@Test void clientSpecUsesConfiguredConfigKey()             // config quarkus.openapi-generator.client.spec.users_api_yaml.config-key=users → configKey "users"
@Test void clientSpecConfigKeyIsSanitized()                // config-key "my.api" → "my_api"
@Test void clientSpecDefaultsToSanitizedRelativePath()     // users-api.yaml → "users_api_yaml"
@Test void clientIncludeAndExcludeAreHonored()             // client.include=a.yaml → only a.yaml; client.exclude=b.yaml → b.yaml skipped
@Test void onlyYamlYmlAndJsonFilesAreRead()                // README.md ignored
@Test void sameFileInClientAndMoquRootsKeepsTheClientOne() // origin CLIENT wins, one spec
```

- [ ] **Step 2: Run to verify they fail** — `mvn -q -pl moqu/deployment test -Dtest=MoquSpecDiscoveryTest`.
- [ ] **Step 3: Implement** `MoquSpecDiscovery`. Copy the 6-line `replaceNonAlphanumericByUnderscores` logic locally (no dependency on `client`). Include/exclude match the file name as the client does (`quarkus.openapi-generator.client.include` / `.exclude`, comma-separated). In `MoquProjectProcessor`, compute roots: client roots = `quarkus.openapi-generator.client.input-base-dir` if set, else `src/main/openapi`, plus `src/test/openapi` when the launch mode is `TEST`, resolved against the application module's project dir (from `CurateOutcomeBuildItem`'s `ApplicationModel.getApplicationModule().getModuleDir()`); Moqu roots = the existing `ClassPathUtils.consumeAsPaths(config.resourceDir(), ...)` directories. Missing roots are skipped.
- [ ] **Step 4: Run deployment tests** — `mvn -q -pl moqu/core,moqu/runtime,moqu/deployment install -DskipTests=false`. Expected: new tests PASS; `MoquProjectProcessorTest` may fail only on the old route paths (rewritten in Task 4).
- [ ] **Step 5: Commit** — `git commit -m "Discover Moqu specs from client and Moqu directories with client config keys"`

---

### Task 4: Deployment — embedded WireMock dev service

**Files:**
- Modify: `moqu/deployment/pom.xml` (add `org.wiremock:wiremock-standalone:${version.org.wiremock}`)
- Create: `moqu/deployment/src/main/java/io/quarkiverse/openapi/generator/moqu/deployment/MoquWiremockServer.java`
- Create: `moqu/deployment/src/main/java/io/quarkiverse/openapi/generator/moqu/deployment/MoquDevServiceProcessor.java`
- Create: `moqu/deployment/src/main/java/io/quarkiverse/openapi/generator/moqu/deployment/MoquMappings.java`
- Delete: `moqu/runtime/src/main/java/io/quarkiverse/openapi/generator/moqu/recorder/MoquRoutesRecorder.java`, the `generateWiremock` step in `devui/MoquWiremockDevUIProcessor.java`
- Modify: `MoquProjectProcessor.consume` (produce one `MoquBuildItem` per `MoquSpec`, carrying `MoquSpec` + `Moqu` or the `MoquParseException`)
- Test: rewrite `moqu/deployment/src/test/java/io/quarkiverse/openapi/generator/MoquProjectProcessorTest.java` as `MoquMockServerTest.java` (`QuarkusUnitTest`)

**Interfaces:**
- Consumes: `MoquSpec`, `Moqu`, `MoquWarning`, `MoquParseException` (Tasks 2–3); `WiremockMapper` (core).
- Produces:
  - `MoquBuildItem(MoquSpec spec, Moqu moqu /* null if failed */, MoquParseException error /* null if ok */)` with `stubCount()`.
  - `final class MoquMappings { static List<StubMapping> toStubMappings(String configKey, Moqu moqu); }` — each URL prefixed with `"/" + configKey`, response headers and body from `WiremockMapper`.
  - `final class MoquWiremockServer implements Startable { void replaceMappings(Map<String, List<StubMapping>> byConfigKey); String baseUrl(); }` — `replaceMappings` resets only the given keys' stubs (stub metadata `moqu-spec=<configKey>`), so a failed spec can keep its previous stubs.
  - Config injected by the dev service: `quarkus.openapi-generator.moqu.url=<baseUrl>` (declare in a runtime `MoquRuntimeConfig` if spike question 4 says so).

- [ ] **Step 1: Write the failing test** (`QuarkusUnitTest`, specs `api.yaml` and a copy with the same path but a different example body as `openapi/other.yaml`, added under `openapi/`):

```java
@Test void servesEachSpecUnderItsOwnPrefix() {
    String base = ConfigProvider.getConfig().getValue("quarkus.openapi-generator.moqu.url", String.class);
    given().get(base + "/openapi_yaml/users/1").then().statusCode(200)
            .header("Content-Type", "application/json").body(containsString("Alice"));
    given().get(base + "/other_yaml/users/1").then().statusCode(200).body(containsString("Bob"));
}

@Test void unknownPathReturns404() {
    given().get(base + "/openapi_yaml/nope").then().statusCode(404);
}
```

(Moqu-dir specs get config keys from their path relative to `openapi/`: `openapi.yaml` → `openapi_yaml`.)

- [ ] **Step 2: Run to verify it fails** — `mvn -q -pl moqu/deployment test -Dtest=MoquMockServerTest`.
- [ ] **Step 3: Implement** the dev service with the mechanism validated in Task 0: one `WireMockServer` per application (port `devservices.port` or dynamic), started only when `devservices.enabled` and the launch mode is dev or test, closed by Quarkus' dev service lifecycle; on each build, call `replaceMappings` with all specs that parsed successfully. Log at INFO once per start: `Moqu mock server started at <baseUrl> (<n> specs, <m> stubs)`.
- [ ] **Step 4: Run** — `mvn -q -pl moqu/deployment test`. Also `mvn -q -pl moqu/runtime dependency:tree | grep -c wiremock` → `0`.
- [ ] **Step 5: Commit** — `git commit -m "Serve Moqu specs from an embedded WireMock dev service"`

---

### Task 5: Deployment — wire generated clients to the mock

**Files:**
- Create: `moqu/deployment/src/main/java/io/quarkiverse/openapi/generator/moqu/deployment/MoquClientWiring.java`
- Modify: `MoquDevServiceProcessor.java`
- Test: `moqu/deployment/src/test/java/io/quarkiverse/openapi/generator/moqu/deployment/MoquClientWiringTest.java` (plain JUnit)

**Interfaces:**
- Produces: `final class MoquClientWiring { record Decision(String configKey, boolean wired, String message) {} static List<Decision> decide(List<MoquBuildItem> specs, MoquConfig config, Predicate<String> isPropertyPresent, String baseUrl); }`
  - Only `Origin.CLIENT` specs are candidates.
  - `wired == true` iff: `config.wireClients()`, `spec().get(key).wireClient()` (default true), `stubCount() > 0`, and neither `quarkus.rest-client.<key>.url` nor `.uri` is present.
  - Messages (exact copy, logged at INFO for wired, WARN for zero stubs, INFO for user URL):
    - wired: `Moqu: REST client '<key>' -> <baseUrl>/<key>`
    - zero stubs: `Moqu: <spec id> has no examples; REST client '<key>' was not redirected to the mock`
    - user URL: `Moqu: REST client '<key>' keeps its configured URL. To use the mock, add: %dev.quarkus.rest-client.<key>.url=${quarkus.openapi-generator.moqu.url}/<key>` (use `%test.` in test mode)
- The dev service config gets `quarkus.rest-client.<key>.url=<baseUrl>/<key>` for each wired decision.

- [ ] **Step 1: Write the failing tests** — `wiresClientSpecWithStubs`, `doesNotWireMoquOnlySpec`, `doesNotWireSpecWithoutStubs` (asserts the zero-stubs message), `userUrlWins` (`isPropertyPresent` true for `.url`), `userUriWins` (for `.uri`), `globalSwitchOff`, `perSpecSwitchOff`, `userUrlMessageUsesTestProfileInTestMode`.
- [ ] **Step 2: Run to verify they fail** — `mvn -q -pl moqu/deployment test -Dtest=MoquClientWiringTest`.
- [ ] **Step 3: Implement**; in the processor, `isPropertyPresent` = `ConfigUtils.isPropertyPresent(name)` (it already resolves the active profile, so both `%dev.` and unprofiled values count).
- [ ] **Step 4: Run** — `mvn -q -pl moqu/deployment test`. Expected: PASS.
- [ ] **Step 5: Commit** — `git commit -m "Point generated REST clients at the Moqu mock when no URL is configured"`

---

### Task 6: Deployment — hot reload and broken-spec tolerance

**Files:**
- Modify: `MoquProjectProcessor.java`, `MoquDevServiceProcessor.java`
- Test: `moqu/deployment/src/test/java/io/quarkiverse/openapi/generator/MoquDevModeTest.java` (`QuarkusDevModeTest`)

**Interfaces:**
- Consumes: `MoquWiremockServer.replaceMappings`, `MoquBuildItem.error()`.

- [ ] **Step 1: Write the failing tests**

```java
@Test void reloadsMappingsWhenSpecChanges() {
    // GET <base>/api_json/users/1 contains "80"; modifyResourceFile("openapi/api.json", c -> c.replace("80", "77")); now contains "77"
}

@Test void keepsLastValidMappingsWhenSpecBreaks() {
    // contains "Alice"; modifyResourceFile("openapi/openapi.yaml", c -> c + "\n  : : not yaml"); the next GET on the mock still returns "Alice"
}

@Test void brokenSpecAtStartupDoesNotStopTheApp() {
    // separate test class/archive with an invalid openapi/broken.yaml plus a valid one: valid spec served, broken one absent
}
```

Assert, by capturing the log (`QuarkusDevModeTest.setLogRecordPredicate`), one ERROR record `Moqu: cannot load spec <id>: Cannot parse OpenAPI v3 spec...` that does not contain the spec text.

- [ ] **Step 2: Run to verify they fail** — `mvn -q -pl moqu/deployment test -Dtest=MoquDevModeTest`.
- [ ] **Step 3: Implement** — parse errors become `MoquBuildItem` with `error` (never thrown out of the build step); on reload the server is reused and `replaceMappings` is called only for specs without error, so a broken spec keeps its previous stubs (or none at first start). Keep `HotDeploymentWatchedFileBuildItem` for Moqu dirs and add the client roots.
- [ ] **Step 4: Run** — `mvn -q -pl moqu/deployment test`. Expected: PASS.
- [ ] **Step 5: Commit** — `git commit -m "Reload Moqu mappings on change and keep the last valid spec on errors"`

---

### Task 7: End-to-end integration test with a generated client, Dev UI data, and docs

**Files:**
- Create: `moqu/integration-tests/pom.xml` (parent, modelled on `client/integration-tests/pom.xml`), `moqu/integration-tests/client-wiring/pom.xml` (deps: `quarkus-openapi-generator`, `quarkus-openapi-generator-moqu-wiremock`, `quarkus-junit5`, `assertj-core`; `quarkus-maven-plugin` with `generate-code` + `build`, as in `client/integration-tests/simple/pom.xml`)
- Create: `moqu/integration-tests/client-wiring/src/main/openapi/users-api.yaml` (GET `/users/{id}` with example `john: 1` → 200 `{"id":1,"name":"John Doe"}` as YAML map, and `ghost: 99` → 404), `.../src/main/openapi/no-examples.yaml` (one operation, no examples), `.../src/main/openapi/configured.yaml` (with examples), `src/main/resources/application.properties` with `quarkus.rest-client.configured_yaml.url=http://localhost:1` (unprofiled)
- Create: `.../src/test/java/io/quarkiverse/openapi/moqu/it/ClientWiringTest.java`
- Modify: root `pom.xml` `it` profile (add `<module>moqu/integration-tests</module>`)
- Modify: `devui/MoquWiremockDevUIProcessor.java`, `moqu/deployment/src/main/resources/dev-ui/qwc-moqu.js` (columns: spec id, stubs, wired client URL or reason, warnings count; header shows the mock base URL)
- Modify: `docs/modules/ROOT/pages/moqu.adoc`

- [ ] **Step 1: Write the failing test**

```java
@QuarkusTest
class ClientWiringTest {
    @RestClient @Inject DefaultApi usersApi;   // generated from users-api.yaml; adjust to the generated interface name

    @Test void generatedClientGetsTheExampleFromTheMock() {
        assertThat(usersApi.getUserById(1)).extracting("name").isEqualTo("John Doe");
    }
    @Test void notFoundExampleIsReturned() {
        assertThatThrownBy(() -> usersApi.getUserById(99)).isInstanceOf(WebApplicationException.class)
                .extracting(e -> ((WebApplicationException) e).getResponse().getStatus()).isEqualTo(404);
    }
    @Test void userConfiguredUrlWins() {
        assertThat(ConfigProvider.getConfig().getValue("quarkus.rest-client.configured_yaml.url", String.class))
                .isEqualTo("http://localhost:1");
    }
    @Test void specWithoutExamplesIsNotWired() {
        assertThat(ConfigProvider.getConfig().getOptionalValue("quarkus.rest-client.no_examples_yaml.url", String.class))
                .isEmpty();
    }
}
```

- [ ] **Step 2: Run to verify it fails** — `mvn -q install -DskipTests -pl moqu -amd && mvn -q -Pit -pl moqu/integration-tests/client-wiring verify`.
- [ ] **Step 3: Implement** — wire the IT module; update the Dev UI page data from `MoquBuildItem` + `MoquClientWiring.Decision` (no new tabs; those are the next plan); rewrite `moqu.adoc` "Getting Started" around the new flow (add dependency → spec in `src/main/openapi` → `quarkus dev` → client calls the mock), document the properties from Task 3, the precedence rule, the opt-in line, and the "no examples → not wired" rule; replace the JSON-string examples with YAML maps; fix `src/resources` → `src/main/resources`. Per the docs rule in memory: say what to do, no "no longer supported" notes.
- [ ] **Step 4: Run** — the command from Step 2, then `mvn -q -pl moqu -amd verify`. Expected: PASS.
- [ ] **Step 5: Commit** — `git commit -m "Add Moqu client wiring integration test, Dev UI data, and docs"`

---

## Follow-up plans (not in this one)

- Dev UI tabs: Endpoints (send, curl, mapping, warnings), Contract (edit, validate, save), Call log (WireMock journal + near-misses) — built on `MoquWiremockServer` via Dev UI build-time JSON-RPC actions in the deployment classloader.
- REST clients tab (phase 2).
- Remaining matching gaps and the blog post (projects 2 and 3 of the design).

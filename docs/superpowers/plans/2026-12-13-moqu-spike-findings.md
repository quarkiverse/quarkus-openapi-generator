# Moqu embedded WireMock spike — findings

**Date:** 2026-12-13
**Setup:** Quarkus 4.0.1, `org.wiremock:wiremock-standalone:3.13.2` in `moqu/deployment`, owned dev service (`DevServicesResultBuildItem.owned()`), `@BuildStep(onlyIf = IsDevServicesSupportedByLaunchMode.class)`. Throwaway code on `spike/moqu-embedded-wiremock` (deleted).

**Verdict:** option B holds. Proceed with Tasks 1–7, with the adjustments below.

| # | Question | Answer |
|---|---|---|
| 1 | Mock answers in a test (`QuarkusExtensionTest`) | Yes. The injected `quarkus.rest-client.spike.url` reached the app and `GET /hello` returned the stub. |
| 2 | Survives dev-mode reload, stubs replaceable | Yes. With a constant `serviceConfig`, Quarkus reused the same instance (same port, same identity) after `modifyResourceFile`. `postStartHook` runs only on first start, so on reload the build step updates the running server through a static holder (`current`). |
| 3 | User config vs dev-service config | User wins: with `quarkus.rest-client.spike.url=http://user` in `application.properties`, the app saw `http://user`. `DevServicesConfigSource` has lower precedence. The `isPropertyPresent` guard stays anyway (it decides the log message and whether to inject). |
| 4 | Undeclared injected key | `quarkus.openapi-generator.moqu.url` logs "Unrecognized configuration property ... provided in DevServicesConfigSource". It must be declared in a runtime config mapping. `quarkus.rest-client.*` also warned, but only because the spike app has no REST client extension. |
| 5 | WireMock on the runtime classpath | No. `moqu/runtime` dependency tree has no `org.wiremock` artifact. |
| 6 | Startup cost, classloading errors | First start 230–340 ms, later starts in the same JVM 6 ms. No Jetty or Jackson conflict (standalone jar is shaded). |

## Adjustments to the plan

- **Required dependencies:** `io.quarkus:quarkus-devservices` in `moqu/runtime` (≈21 KB; provides `DevServicesConfigSource`, without it injected config never reaches the app) and `io.quarkus:quarkus-devservices-deployment` in `moqu/deployment` (enforced by extension dependency verification). Add both in Task 4.
- **Test framework:** Quarkus 4 renamed `QuarkusUnitTest` to `QuarkusExtensionTest`. Use it wherever the plan says `QuarkusUnitTest`.
- **Config injection API:** use `configProvider(Function<T, Map<String, String>>)`; the `Map<String, Function>` overload is deprecated for removal.
- **Reload mechanism (Tasks 4 and 6):** `serviceConfig` = the port setting (restart only if the configured port changes); keep a static reference to the running `MoquWiremockServer`, set in `postStartHook`, cleared in `close()`; each build step run calls `replaceMappings` on it when it is running, and the `postStartHook` applies the initial mappings.
- **Declare `quarkus.openapi-generator.moqu.url`** in a new runtime `@ConfigMapping(prefix = "quarkus.openapi-generator.moqu")` + `@ConfigRoot(phase = RUN_TIME)` interface as `Optional<String> url()` (Task 4). Since `MoquConfig` uses the same prefix at build time, put `url` in a separate `MoquRuntimeConfig` interface.

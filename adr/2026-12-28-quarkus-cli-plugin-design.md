# Quarkus CLI Plugin - Design Specification

**Date:** 2026-12-28
**Status:** Proposed
**Issue:** [#344](https://github.com/quarkiverse/quarkus-openapi-generator/issues/344)

## Context

Issue #344 asks to make the extension available as a Quarkus CLI plugin. It has no further detail.

Since the issue was opened, the project grew from a client generator to three parts: the client generator, the server generator (`apicurio` and `openapitools`) and Moqu. All of them run only inside a Quarkus build, as `CodeGenProvider` implementations or build steps.

The Quarkus CLI supports plugins. An extension lists them under `cli-plugins` in `quarkus-extension.yaml`, as Maven coordinates of a runnable jar, and the CLI runs them through JBang. In the Quarkiverse, `quarkus-helm` and `quarkus-operator-sdk` already ship a `cli` module this way.

## Decision

Add a `cli` module that runs the existing generators outside a build and register it as a Quarkus CLI plugin.

### 1. Features

```
quarkus openapi-generator generate client <spec> [-o <dir>] [--base-package <pkg>]
                                          [--config <file>] [-D<key>=<value>]...

quarkus openapi-generator generate server <spec> [-o <dir>] [--generator apicurio|openapitools]
                                          [--base-package <pkg>] [--reactive] [--builders]
                                          [--config <file>] [-D<key>=<value>]...

quarkus openapi-generator moqu <spec> [-o <dir>]
```

| Command | What it does |
|---|---|
| `generate client` | Writes the REST client sources for one spec file to a directory. |
| `generate server` | Writes the server sources for one spec file. `--generator` selects the tool and defaults to `apicurio`, as in the build. |
| `moqu` (optional) | Writes the WireMock mappings that Moqu derives from a spec. |

Every command and group has generated `--help`. Exit codes: `0` success, `1` generation failed, `2` usage error.

### 2. Configuration

The CLI adds no configuration model of its own. Each command builds a `SmallRyeConfig` with the existing `quarkus.openapi-generator.*` keys and passes it to the same code the build uses.

Sources, highest precedence first:

1. `-D<key>=<value>`
2. Named flags. `--base-package` sets the per-spec `base-package` key; `--generator`, `--reactive` and `--builders` set `quarkus.openapi-generator.server.use`, `use-reactive` and `use-builders`.
3. `--config <file>`, a properties file such as the project's `application.properties`.

Only the most common options get a named flag. The rest go through `-D` or `--config`, so a new extension option needs no CLI change. The target is the same output as the build for the same spec and configuration.

### 3. Not included

- Changing the project: adding the extension, copying the spec, editing `application.properties`.
- The dependency checks of the build (`quarkus-rest-client-jackson`, `quarkus-hibernate-validator`). They read the application model, which the CLI does not have.
- Dev mode or build integration.
- Multi-spec server configuration through flags. It works through `--config`.

### 4. Distribution

- Module `cli`, artifactId `quarkus-openapi-generator-cli`, released with the extension.
- The client `quarkus-extension.yaml` lists it under `cli-plugins`. Whether the server extension lists it too is open.
- The Quarkus CLI derives the command name from the artifactId by removing the `quarkus-` prefix and the `-cli` suffix, which gives `quarkus openapi-generator`.

### 5. CLI framework: Aesh

Use `org.aesh:aesh` with `AeshRuntimeRunner` in a plain Java `main`. The module is not a Quarkus application.

- The Quarkus BOM (4.0.1) already manages `org.aesh:aesh`, so no version property is needed.
- A local spike with Aesh 3.19.4 on Java 21 covered what the plugin needs: three levels of subcommands, generated help, required arguments, and `-D<key>=<value>` into a map.
- The project is active: 3.19.4 was released on 2026-12-10. The latest picocli release is 4.7.7, from 2025-04-19.
- `AeshRuntimeRunner.execute()` returns the result and does not exit the process, so `main` maps it to the exit code.

Not tried yet: running through JBang, Windows, native image.

### 6. Changes to the existing modules

The generators are reachable only through `CodeGenContext` today. Two refactors with no behavior change make them callable from the CLI:

- **Client**: move the configuration-to-wrapper mapping out of `OpenApiGeneratorCodeGenBase.doGenerate` (a `protected` method) into a public class that takes `OpenApiGeneratorOptions`.
- **Server**: for each generator, extract the per-spec work out of `trigger(CodeGenContext)` into a public method that takes `ServerCodegenSpec`, `Config` and the output directory. For `apicurio` this includes the YAML to JSON conversion and the return type injection, which are private today.

Moqu needs no change: `moqu/core` does not depend on Quarkus.

The `cli` module depends on the `deployment` artifacts of the client and the server, and on `moqu/core`.

## Consequences

- Users can generate code without a project or a build, for example to inspect the output or to script it.
- The build and the CLI share one code path, so options cannot drift apart. The refactors above are the price.
- The CLI classpath includes `quarkus-core-deployment` through the `deployment` artifacts. Its size and start time were not measured.
- Without the application model, the CLI can generate code that needs a dependency the target project does not have. The docs have to say so.
- The Quarkus CLI guide warns that a plugin's version comes from the extension catalog and not from the project, so the plugin and the extension in a project can differ.
- Aesh is maintained mostly by one person and releases often. Staying on the BOM version limits the churn.

## Alternatives considered

- **picocli.** The Quarkus CLI itself and the `quarkus-helm` and `quarkus-operator-sdk` plugins use it, so it is the proven path for plugins. It stays as the fallback if Aesh fails on packaging, JBang or Windows. The framework is confined to the `cli` module, so a switch does not touch the refactors.
- **A Quarkus application as the CLI**, as `quarkus-helm` does. It gives `@QuarkusMainTest` and uber-jar packaging, but the generator's `deployment` artifacts would become dependencies of an application. The effect on the CLI's own build was not tried.
- **Extract `core` modules without Quarkus dependencies**, as Moqu has. It gives a lighter CLI but is a larger change. It can follow if the classpath turns out to be a problem.
- **A project helper instead of a generator**: add the extension, copy the spec, write the properties. It needs none of the refactors, but it does not make the generators available from the CLI.

## Open questions

1. Is generation outside the build the intended scope of #344?
2. Command name: `quarkus openapi-generator` or `quarkus openapi`? The second needs the artifactId `quarkus-openapi-cli`.
3. Is `moqu` part of this, or a separate request?
4. Is `-o` required, or does it have a default?
5. Does the Quarkus CLI forward `-D` arguments to a plugin unchanged? It has a `-D` option on its root command.
6. What happens when two extensions declare the same plugin?

## Work breakdown

I am already working on these sub-issues, but the open questions above have to be settled first.

1. `cli` module with the command skeleton.
2. Client entry point.
3. Server entry points.
4. `generate client`.
5. `generate server`.
6. `moqu` (optional).
7. Plugin registration in the extension metadata.
8. Docs page.

Items 1 to 3 are independent of each other.

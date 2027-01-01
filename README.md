<img src="https://raw.githubusercontent.com/jeka-dev/jeka/master/docs/images/plugins/pitest.png" alt="PIT + JeKa" width="360">

# PIT Mutation Testing Plugin for JeKa

[![Build](https://img.shields.io/github/actions/workflow/status/jeka-dev/pitest-plugin/main.yml?branch=master)](https://github.com/jeka-dev/pitest-plugin/actions/workflows/main.yml)
[![Maven Central](https://img.shields.io/badge/dynamic/xml?url=https%3A%2F%2Frepo1.maven.org%2Fmaven2%2Fdev%2Fjeka%2Fpitest-plugin%2Fmaven-metadata.xml&query=%2F%2Frelease&label=maven-central&color=orange)](https://central.sonatype.com/artifact/dev.jeka/pitest-plugin)
[![JeKa](https://img.shields.io/badge/JeKa-0.12.0-blue)](https://jeka.dev)
[![License](https://img.shields.io/github/license/jeka-dev/pitest-plugin)](LICENSE)

Runs [PIT](https://pitest.org) mutation testing on a JeKa project.

PIT changes the compiled code (*mutants*: `>` becomes `>=`, a return value becomes `0`...) and runs the tests
against each change. A mutant that no test detects shows a gap in the tests, even where line coverage is 100%.

This plugin:

- runs PIT on the project's compiled main and test classes, with its test runtime classpath;
- fetches PIT (`org.pitest:pitest-command-line`) and its JUnit 5 plugin (`org.pitest:pitest-junit5-plugin`) from
  the project's repositories, and adds the JUnit Platform launcher matching the project's JUnit version;
- runs PIT in a forked JVM, on the project's JDK, so PIT and the project don't share a classloader with JeKa;
- writes the reports in `jeka-output/pitest`;
- fails the build when a mutation score or coverage threshold is not met.

Tests must run on the JUnit Platform (JUnit 5 or 6). The project must be built with the `project` KBean.

Resources:
- Command-line documentation: `jeka pitest: --doc`, or `jeka -cp=dev.jeka:pitest-plugin:0.12.5-0 pitest: --doc`.
- Source code: [PitestKBean](jeka-src/dev/jeka/plugins/pitest/PitestKBean.java).
- PIT command-line options: https://pitest.org/quickstart/commandline/

## Initialization

**Not needed.** `@pitest=on` changes nothing in the build. With the plugin in `jeka.classpath`, call its methods: naming it on
the command line [initializes it](https://jeka-dev.github.io/jeka/concepts/kbean-lifecycle/#which-kbeans-are-initialized).

| Command | Without initialization | With initialization |
|---|---|---|
| `jeka pitest: run` | Runs the mutation tests, compiling the project if needed. | Same. |
| `jeka project: build` | Doesn't run the mutation tests. | Same: run them with `pitest: run`. |

## Configuration

*This plugin requires JeKa 0.12.0 or greater. Tested with JeKa 0.12.5.*

Add the plugin to the JeKa classpath in *jeka.properties*:

```properties
jeka.classpath=dev.jeka:pitest-plugin:0.12.5-0

# Optional: fail when less than 80% of the mutants are killed, or less than 90% of the lines are covered
@pitest.mutationThreshold=80
@pitest.coverageThreshold=90
```

Then run:

```shell
jeka pitest: run
```

The project is compiled if needed, then PIT runs. Open `jeka-output/pitest/index.html` to see the surviving mutants,
line by line.

Properties can also be passed on the command line:

```shell
jeka pitest: run "targetClasses=com.example.core.*" mutators=STRONGER threads=4
```

## Properties

| Property | Default | Description |
|---|---|---|
| `pitestVersion` | `1.30.2` | Version of PIT (`org.pitest:pitest-command-line`). |
| `junit5PluginVersion` | `1.2.3` | Version of the PIT JUnit 5 plugin (`org.pitest:pitest-junit5-plugin`). |
| `targetClasses` | `<base package>.*` | Comma-separated globs of the classes to mutate. By default, the base package is the longest package shared by all the main classes. |
| `targetTests` | `<base package>.*` | Comma-separated globs of the test classes to run. By default, computed from the test classes. |
| `mutators` | PIT's `DEFAULTS` | Comma-separated [mutators or groups](https://pitest.org/quickstart/mutators/), e.g. `STRONGER`. |
| `threads` | `1` | Number of threads PIT uses. |
| `mutationThreshold` | `0` | Mutation score, in percent, below which the build fails. `0` disables the check. |
| `coverageThreshold` | `0` | Line coverage, in percent, below which the build fails. `0` disables the check. |
| `formats` | `HTML` | Comma-separated report formats: `HTML`, `XML`, `CSV`. |
| `timestampedReports` | `false` | If `true`, each run writes its reports in a new timestamped sub-directory. |
| `extraArgs` | | Extra arguments passed as is to PIT, e.g. `--excludedClasses=com.example.Generated* --jvmArgs=-Xmx1g`. |

With version `0.12.0-0` or older, `formats` is named `outputFormats`.

Set them in *jeka.properties* as `@pitest.<property>=<value>`, or on the command line as `pitest: <property>=<value>`.

## Examples

See [samples/sample-1](samples/sample-1): its tests leave two mutants alive, so `pitest: run` passes its 50%
threshold, and `pitest: run mutationThreshold=100` fails.

_______________
## Contributors

The plugin code lies in *jeka-src* and so is built using the *base* KBean instead of *project*.

```shell
./jeka jekasrc: test pack                          # quick tests
JEKA_RUN_SLOW_TEST=true ./jeka jekasrc: test pack  # also runs PIT on the sample (needs the network)
```

### How to release?

Versions are `<JeKa version>-<n>`, e.g. `0.11.77-0`: the JeKa version is the one the release is built with
(`jeka.version`), which is also its lowest compatible JeKa version.
Creating a tag triggers a build and a publication on Maven Central, for example with the
[GitHub release mechanism](https://github.com/jeka-dev/pitest-plugin/releases).

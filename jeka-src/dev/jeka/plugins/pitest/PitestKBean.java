/*
 * Copyright 2014-2026  the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *       https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 *  limitations under the License.
 */

package dev.jeka.plugins.pitest;

import dev.jeka.core.api.depmanagement.JkCoordinateFileProxy;
import dev.jeka.core.api.depmanagement.JkDepSuggest;
import dev.jeka.core.api.depmanagement.JkDependencySet;
import dev.jeka.core.api.depmanagement.JkRepoSet;
import dev.jeka.core.api.depmanagement.resolution.JkDependencyResolver;
import dev.jeka.core.api.file.JkPathSequence;
import dev.jeka.core.api.file.JkPathTree;
import dev.jeka.core.api.java.JkJavaProcess;
import dev.jeka.core.api.java.JkJavaVersion;
import dev.jeka.core.api.project.JkProject;
import dev.jeka.core.api.system.JkLog;
import dev.jeka.core.api.system.JkProcResult;
import dev.jeka.core.api.utils.JkUtilsJdk;
import dev.jeka.core.api.utils.JkUtilsString;
import dev.jeka.core.tool.JkDoc;
import dev.jeka.core.tool.JkDocUrl;
import dev.jeka.core.tool.JkException;
import dev.jeka.core.tool.KBean;
import dev.jeka.core.tool.builtins.project.ProjectKBean;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Collectors;

@JkDoc("""
        Mutation testing with PIT (pitest.org): measures how well the tests detect changes in the code.
        
        Runs PIT in a forked JVM on the compiled main and test classes of the project, with its test runtime \
        classpath. Tests must run on the JUnit Platform (JUnit 5 or 6).
        Reports are written in 'jeka-output/pitest'. The build fails when a threshold is not met.
        """)
@JkDocUrl("https://github.com/jeka-dev/pitest-plugin")
public class PitestKBean extends KBean {

    private static final String MAIN_CLASS = "org.pitest.mutationtest.commandline.MutationCoverageReport";

    private static final String LAUNCHER_CLASS = "org.junit.platform.launcher.Launcher";

    private static final String PLATFORM_COMMONS_JAR_PREFIX = "junit-platform-commons-";

    @JkDoc("Version of PIT, resolved as 'org.pitest:pitest-command-line'.")
    @JkDepSuggest(versionOnly = true, hint = "org.pitest:pitest-command-line:")
    public String pitestVersion = "1.30.2";

    @JkDoc("Version of the PIT JUnit 5 plugin, resolved as 'org.pitest:pitest-junit5-plugin'.")
    @JkDepSuggest(versionOnly = true, hint = "org.pitest:pitest-junit5-plugin:")
    public String junit5PluginVersion = "1.2.3";

    @JkDoc("Comma-separated globs of the classes to mutate, e.g. 'com.example.*'. " +
            "When not set, '<base package>.*', the base package being the longest one shared by all main classes.")
    public String targetClasses;

    @JkDoc("Comma-separated globs of the test classes to run, e.g. 'com.example.*Test'. " +
            "When not set, '<base package>.*', computed from the test classes.")
    public String targetTests;

    @JkDoc("Comma-separated mutators or mutator groups, e.g. 'STRONGER' or 'DEFAULTS,REMOVE_CONDITIONALS'. " +
            "When not set, PIT uses its 'DEFAULTS' group.")
    public String mutators;

    @JkDoc("Number of threads PIT uses to analyse the mutants.")
    public int threads = 1;

    @JkDoc("Mutation score, in percent, below which the build fails. 0 disables the check.")
    public int mutationThreshold = 0;

    @JkDoc("Line coverage, in percent, below which the build fails. 0 disables the check.")
    public int coverageThreshold = 0;

    @JkDoc("Comma-separated report formats: HTML, XML, CSV.")
    public String outputFormats = "HTML";

    @JkDoc("If true, each run writes its reports in a new timestamped sub-directory of 'jeka-output/pitest'.")
    public boolean timestampedReports = false;

    @JkDoc("Extra arguments passed as is to PIT, e.g. '--excludedClasses=com.example.Generated* --jvmArgs=-Xmx1g'. " +
            "See https://pitest.org/quickstart/commandline/")
    public String extraArgs;

    @JkDoc("Runs PIT mutation coverage on the project, compiling it first if needed. " +
            "Fails if PIT fails or a threshold is not met.")
    public void run() {
        JkProject project = load(ProjectKBean.class).project;
        project.compilation.runIfNeeded();
        project.test.compilation.runIfNeeded();

        Path classDir = project.compilation.layout.resolveClassDir();
        Path testClassDir = project.test.compilation.layout.resolveClassDir();
        String effectiveTargetClasses = JkUtilsString.isBlank(targetClasses)
                ? defaultGlobs(classDir, "main") : targetClasses.trim();
        String effectiveTargetTests = JkUtilsString.isBlank(targetTests)
                ? defaultGlobs(testClassDir, "test") : targetTests.trim();
        Path reportDir = project.getOutputDir().resolve("pitest");

        JkLog.startTask("pitest");
        JkLog.info("Target classes: %s", effectiveTargetClasses);
        JkLog.info("Target tests  : %s", effectiveTargetTests);

        JkRepoSet repos = project.dependencyResolver.getRepos();
        JkPathSequence classpath = project.test.getTestClasspath();
        classpath = withJunitPlatformLauncher(classpath, repos);
        classpath = classpath.and(pitJars(repos)).withoutDuplicates();

        List<String> args = new ArrayList<>();
        args.add("--reportDir");
        args.add(reportDir.toString());
        args.add("--targetClasses");
        args.add(effectiveTargetClasses);
        args.add("--targetTests");
        args.add(effectiveTargetTests);
        String sourceDirs = project.compilation.layout.resolveSources().getRootDirsOrZipFiles().stream()
                .filter(Files::isDirectory)
                .map(Path::toString)
                .collect(Collectors.joining(","));
        if (!sourceDirs.isEmpty()) {
            args.add("--sourceDirs");
            args.add(sourceDirs);
        }
        args.add("--outputFormats");
        args.add(outputFormats);
        args.add("--timestampedReports=" + timestampedReports);
        args.add("--threads");
        args.add(Integer.toString(threads));
        if (!JkUtilsString.isBlank(mutators)) {
            args.add("--mutators");
            args.add(mutators.trim());
        }
        if (mutationThreshold > 0) {
            args.add("--mutationThreshold");
            args.add(Integer.toString(mutationThreshold));
        }
        if (coverageThreshold > 0) {
            args.add("--coverageThreshold");
            args.add(Integer.toString(coverageThreshold));
        }
        if (JkLog.isVerbose()) {
            args.add("--verbose");
        }
        if (!JkUtilsString.isBlank(extraArgs)) {
            args.addAll(Arrays.asList(JkUtilsString.parseCommandline(extraArgs)));
        }

        Path jdkHome = jdkHome(project);
        JkJavaProcess process = jdkHome == null
                ? JkJavaProcess.ofJava(MAIN_CLASS)
                : JkJavaProcess.ofJavaFromJdk(jdkHome, MAIN_CLASS);
        JkProcResult result = process
                .setClasspath(classpath)
                .addParams(args)
                .setLogCommand(JkLog.isVerbose())
                .setDestroyAtJvmShutdown(true)
                .setFailOnError(false)
                .exec();
        if (result.getExitCode() != 0) {
            throw new JkException("PIT failed with exit code %s: a mutation or coverage threshold is not met, " +
                    "or the analysis could not run. See the PIT output above.", result.getExitCode());
        }
        JkLog.info("PIT reports written in %s", reportDir);
        JkLog.endTask();
    }

    private List<Path> pitJars(JkRepoSet repos) {
        JkDependencySet dependencies = JkDependencySet.of()
                .and("org.pitest:pitest-command-line:" + pitestVersion)
                .and("org.pitest:pitest-junit5-plugin:" + junit5PluginVersion);
        return JkDependencyResolver.of(repos).resolveFiles(dependencies);
    }

    // The PIT JUnit 5 plugin needs the JUnit Platform launcher, of the version of the platform used by the tests.
    private static JkPathSequence withJunitPlatformLauncher(JkPathSequence classpath, JkRepoSet repos) {
        if (classpath.findEntryContainingClass(LAUNCHER_CLASS) != null) {
            return classpath;
        }
        String platformVersion = classpath.toList().stream()
                .map(path -> path.getFileName().toString())
                .filter(name -> name.startsWith(PLATFORM_COMMONS_JAR_PREFIX) && name.endsWith(".jar"))
                .map(name -> name.substring(PLATFORM_COMMONS_JAR_PREFIX.length(), name.length() - ".jar".length()))
                .findFirst()
                .orElseThrow(() -> new JkException("No JUnit Platform found in the test classpath: " +
                        "PIT runs JUnit 5 or 6 tests only. Add 'org.junit.jupiter:junit-jupiter' to the test dependencies."));
        JkLog.verbose("Add junit-platform-launcher %s to the PIT classpath.", platformVersion);
        Path launcher = JkCoordinateFileProxy.of(repos,
                "org.junit.platform:junit-platform-launcher:" + platformVersion).get();
        return classpath.and(launcher);
    }

    // PIT runs on the JDK of the project, so its minions, which run the tests, do too.
    private static Path jdkHome(JkProject project) {
        JkJavaVersion targetVersion = project.getJvmTargetVersion();
        if (targetVersion == null || JkJavaVersion.ofCurrent().equals(targetVersion)) {
            return null;
        }
        Path explicitHome = project.compilerToolChain.getJdks().getHome(targetVersion);
        if (explicitHome != null) {
            return explicitHome;
        }
        return JkUtilsJdk.getJdk(project.compilerToolChain.getJavaDistrib(), targetVersion.toString());
    }

    /*
     * Returns '<base package>.*', where base package is the longest package shared by all the classes of the
     * directory. When they share none, returns a glob per top-level package or class of the default package.
     */
    static String defaultGlobs(Path classDir, String kind) {
        List<String> classNames = Files.isDirectory(classDir)
                ? JkPathTree.of(classDir).getFiles().stream()
                    .map(path -> classDir.relativize(path).toString().replace('\\', '/'))
                    .filter(name -> name.endsWith(".class"))
                    .filter(name -> !name.endsWith("module-info.class") && !name.endsWith("package-info.class"))
                    .map(name -> name.substring(0, name.length() - ".class".length()).replace('/', '.'))
                    .toList()
                : List.of();
        if (classNames.isEmpty()) {
            throw new JkException("No compiled %s classes found in %s: nothing to run PIT on.", kind, classDir);
        }
        List<String> common = null;
        for (String className : classNames) {
            List<String> packageSegments = packageSegments(className);
            if (common == null) {
                common = new ArrayList<>(packageSegments);
            } else {
                int i = 0;
                while (i < common.size() && i < packageSegments.size() && common.get(i).equals(packageSegments.get(i))) {
                    i++;
                }
                common = new ArrayList<>(common.subList(0, i));
            }
        }
        if (!common.isEmpty()) {
            return String.join(".", common) + ".*";
        }
        TreeSet<String> globs = new TreeSet<>();
        for (String className : classNames) {
            List<String> packageSegments = packageSegments(className);
            if (packageSegments.isEmpty()) {
                int dollar = className.indexOf('$');
                globs.add((dollar < 0 ? className : className.substring(0, dollar)) + "*");
            } else {
                globs.add(packageSegments.get(0) + ".*");
            }
        }
        return String.join(",", globs);
    }

    private static List<String> packageSegments(String className) {
        int lastDot = className.lastIndexOf('.');
        if (lastDot < 0) {
            return List.of();
        }
        return Arrays.asList(className.substring(0, lastDot).split("\\."));
    }

}

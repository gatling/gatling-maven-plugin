
/*
 * Copyright 2011-2025 GatlingCorp (https://gatling.io)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.gatling.mojo;

import static io.gatling.mojo.MojoConstants.BROWSER_RECORDER_MAIN_CLASS;

import io.gatling.plugin.GatlingConstants;
import io.gatling.plugin.util.Fork;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import org.apache.maven.model.Resource;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.toolchain.Toolchain;

/**
 * Mojo to run the gatling-browser recorder, which records a flow in a browser and generates a
 * Gatling simulation. The project must have gatling-browser as a test dependency.
 */
@Mojo(name = "browser-recorder", requiresDependencyResolution = ResolutionScope.TEST)
public final class BrowserRecorderMojo extends AbstractGatlingMojo {

  static final String BROWSER_RECORDER_CLASS_FILE =
      BROWSER_RECORDER_MAIN_CLASS.replace('.', '/') + ".class";

  // On Ctrl+C, the recorder stops the browser (10 s at most), then saves and generates the code.
  private static final long STOP_TIMEOUT_SECONDS = 60;

  /** The URL the recording starts from. */
  @Parameter(property = "gatling.browserRecorder.url")
  private String url;

  /** The name of the recording and of the generated simulation. */
  @Parameter(property = "gatling.browserRecorder.name")
  private String name;

  /** The package of the generated classes. Without it, the recorder picks one. */
  @Parameter(property = "gatling.browserRecorder.package")
  private String packageName;

  /**
   * Other recorder options, passed as is after the ones above, e.g. {@code --from 3}. They're split
   * on whitespace, so a value can't contain a space.
   */
  @Parameter(property = "gatling.browserRecorder.args")
  private String args;

  @Override
  public void execute() throws MojoExecutionException, MojoFailureException {
    List<String> classpath;
    List<String> recorderArgs;
    try {
      // The test resource source directories come first: the project's logback-test.xml then
      // applies without a process-test-resources phase.
      classpath = new ArrayList<>(testResourcesDirectories());
      classpath.addAll(buildTestClasspath());
      recorderArgs =
          recorderArgs(
              mavenProject.getBasedir().getCanonicalPath(),
              url,
              name,
              packageName,
              splitArgs(args));
    } catch (Exception e) {
      throw new MojoExecutionException("Failed to prepare the browser recorder", e);
    }

    if (!containsBrowserRecorder(classpath)) {
      throw new MojoExecutionException(
          "The browser recorder ("
              + BROWSER_RECORDER_MAIN_CLASS
              + ") isn't on the test classpath: add the io.gatling:gatling-browser (Scala) or"
              + " io.gatling:gatling-browser-java (Java, Kotlin) test dependency");
    }

    Toolchain toolchain = toolchainManager.getToolchainFromBuildContext("jdk", session);
    Fork forkedRecorder =
        newFork(
            BROWSER_RECORDER_MAIN_CLASS,
            classpath,
            GatlingConstants.DEFAULT_JVM_OPTIONS_BASE,
            recorderArgs,
            toolchain,
            null);

    AtomicBoolean shuttingDown = new AtomicBoolean();
    Thread waitForRecorder =
        new Thread(
            () -> {
              shuttingDown.set(true);
              waitForChildProcesses();
            },
            "gatling-browser-recorder-wait");
    Runtime.getRuntime().addShutdownHook(waitForRecorder);
    try {
      forkedRecorder.run();
    } catch (Fork.ForkException e) {
      if (!shuttingDown.get()) {
        // The recorder already printed its error message.
        throw new MojoFailureException(
            "The browser recorder failed with exit code " + e.exitValue + ", see its output above");
      }
    } catch (Exception e) {
      throw new MojoExecutionException("Browser recorder execution failed", e);
    } finally {
      try {
        Runtime.getRuntime().removeShutdownHook(waitForRecorder);
      } catch (IllegalStateException e) {
        // The JVM is shutting down: the hook must run.
      }
    }
  }

  /**
   * Waits for the recorder to save the recording and to print its report. Maven exits when its
   * shutdown hooks complete, which can be before the recorder's output is complete.
   */
  private static void waitForChildProcesses() {
    CompletableFuture<?>[] exits =
        ProcessHandle.current()
            .children()
            .map(child -> {
              // A terminal's Ctrl+C also goes to the recorder, but a kill of the Maven process
              // only does not. On Windows, destroy() kills the process at once: don't use it.
              if (child.supportsNormalTermination()) {
                child.destroy();
              }
              return child.onExit();
            })
            .toArray(CompletableFuture[]::new);
    try {
      CompletableFuture.allOf(exits).get(STOP_TIMEOUT_SECONDS, TimeUnit.SECONDS);
    } catch (Exception e) {
      // Timeout or interruption: let Maven exit.
    }
  }

  private List<String> testResourcesDirectories() {
    return mavenProject.getTestResources().stream()
        .map(Resource::getDirectory)
        .map(Path::of)
        .filter(Files::isDirectory)
        .map(Path::toString)
        .collect(Collectors.toList());
  }

  static List<String> recorderArgs(
      String projectDirectory, String url, String name, String packageName, List<String> extra) {
    List<String> args = new ArrayList<>(List.of("--project", projectDirectory));
    if (url != null) {
      args.addAll(List.of("--url", url));
    }
    if (name != null) {
      args.addAll(List.of("--name", name));
    }
    if (packageName != null) {
      args.addAll(List.of("--package", packageName));
    }
    args.addAll(extra);
    return args;
  }

  static List<String> splitArgs(String args) {
    if (args == null || args.isBlank()) {
      return List.of();
    }
    return Arrays.asList(args.trim().split("\\s+"));
  }

  static boolean containsBrowserRecorder(List<String> classpath) {
    for (String element : classpath) {
      File file = new File(element);
      if (file.isDirectory()) {
        if (new File(file, BROWSER_RECORDER_CLASS_FILE).isFile()) {
          return true;
        }
      } else if (file.isFile()) {
        try (JarFile jar = new JarFile(file)) {
          if (jar.getEntry(BROWSER_RECORDER_CLASS_FILE) != null) {
            return true;
          }
        } catch (IOException e) {
          // Not a jar: skip it.
        }
      }
    }
    return false;
  }
}

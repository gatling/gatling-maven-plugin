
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.apache.maven.model.Resource;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.toolchain.Toolchain;

/**
 * Mojo to run gatling-browser's recorder, which records a browser session as a Gatling browser
 * simulation. The project must depend on gatling-browser.
 */
@Mojo(
    name = "browser-recorder",
    defaultPhase = LifecyclePhase.INTEGRATION_TEST,
    requiresDependencyResolution = ResolutionScope.TEST)
public final class BrowserRecorderMojo extends AbstractGatlingMojo {

  private static final Pattern PACKAGE_NAME =
      Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)*");

  /** The URL the recording starts from. */
  @Parameter(property = "gatling.browserRecorder.url")
  private String url;

  /** The name of the recording and of the generated simulation. */
  @Parameter(property = "gatling.browserRecorder.name")
  private String name;

  /**
   * The package of the generated class. Defaults to the project's groupId, unless it's not a valid
   * package name (e.g. it contains hyphens), in which case the class goes in the default package.
   */
  @Parameter(property = "gatling.browserRecorder.package")
  private String packageName;

  /**
   * Any other recorder options, as one string split on whitespace, single and double quotes
   * grouping words, e.g. {@code --from 3 --parameterize}. They're passed last, so they override the
   * options above.
   */
  @Parameter(property = "gatling.browserRecorder.args")
  private String args;

  @Override
  public void execute() throws MojoExecutionException, MojoFailureException {
    try {
      List<String> classpath = new ArrayList<>(testResourcesDirectories());
      classpath.addAll(buildTestClasspath());
      String groupId = mavenProject.getGroupId();
      String resolvedPackageName = resolvePackageName(packageName, groupId);
      if (resolvedPackageName == null && groupId != null) {
        getLog()
            .info(
                "The groupId "
                    + groupId
                    + " isn't a valid package name, recording in the default package (set"
                    + " gatling.browserRecorder.package to pick one)");
      }
      List<String> recorderArgs =
          recorderArgs(
              mavenProject.getBasedir().getCanonicalPath(),
              url,
              name,
              resolvedPackageName,
              splitArgs(args));
      Toolchain toolchain = toolchainManager.getToolchainFromBuildContext("jdk", session);
      Fork forkedRecorder =
          newFork(
              BROWSER_RECORDER_MAIN_CLASS,
              classpath,
              GatlingConstants.DEFAULT_JVM_OPTIONS_BASE,
              recorderArgs,
              toolchain,
              null);
      forkedRecorder.run();
    } catch (MojoExecutionException | MojoFailureException e) {
      throw e;
    } catch (Exception e) {
      throw new MojoExecutionException("Browser recorder execution failed", e);
    }
  }

  /**
   * The test resource source directories (e.g. src/test/resources), so that the project's
   * logback-test.xml applies without the resources being copied to target/test-classes first.
   */
  private List<String> testResourcesDirectories() {
    return mavenProject.getTestResources().stream()
        .map(Resource::getDirectory)
        .map(Path::of)
        .filter(Files::isDirectory)
        .map(Path::toString)
        .collect(Collectors.toList());
  }

  /**
   * The explicit package as is (the recorder validates it), else the groupId if it's a valid
   * package name, else null (default package).
   */
  static String resolvePackageName(String explicitPackageName, String groupId) {
    if (explicitPackageName != null) {
      return explicitPackageName;
    }
    return groupId != null && PACKAGE_NAME.matcher(groupId).matches() ? groupId : null;
  }

  static List<String> recorderArgs(
      String projectDirectory, String url, String name, String packageName, List<String> userArgs) {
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
    // last, so the user's options override the ones above: the recorder keeps an option's last
    // value
    args.addAll(userArgs);
    return args;
  }

  static List<String> splitArgs(String args) throws MojoExecutionException {
    List<String> result = new ArrayList<>();
    if (args == null) {
      return result;
    }
    StringBuilder current = new StringBuilder();
    boolean inArg = false;
    char quote = 0;
    for (int i = 0; i < args.length(); i++) {
      char c = args.charAt(i);
      if (quote != 0) {
        if (c == quote) {
          quote = 0;
        } else {
          current.append(c);
        }
      } else if (c == '"' || c == '\'') {
        quote = c;
        inArg = true;
      } else if (Character.isWhitespace(c)) {
        if (inArg) {
          result.add(current.toString());
          current.setLength(0);
          inArg = false;
        }
      } else {
        current.append(c);
        inArg = true;
      }
    }
    if (quote != 0) {
      throw new MojoExecutionException(
          "Unbalanced " + quote + " quote in gatling.browserRecorder.args: " + args);
    }
    if (inArg) {
      result.add(current.toString());
    }
    return result;
  }
}

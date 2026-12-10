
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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BrowserRecorderMojoTest {

  @TempDir Path tempDir;

  private Path jar(String fileName, String entry) throws IOException {
    Path jar = tempDir.resolve(fileName);
    try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
      out.putNextEntry(new JarEntry(entry));
      out.closeEntry();
    }
    return jar;
  }

  @Test
  void allOptions() {
    Assertions.assertEquals(
        List.of(
            "--project",
            "/work/app",
            "--url",
            "https://example.com",
            "--name",
            "Checkout",
            "--package",
            "com.example",
            "--from",
            "3"),
        BrowserRecorderMojo.recorderArgs(
            "/work/app", "https://example.com", "Checkout", "com.example", List.of("--from", "3")));
  }

  @Test
  void onlyProject() {
    Assertions.assertEquals(
        List.of("--project", "/work/app"),
        BrowserRecorderMojo.recorderArgs("/work/app", null, null, null, List.of()));
  }

  @Test
  void extraArgsOnly() {
    Assertions.assertEquals(
        List.of("--project", "/work/app", "--name", "Checkout", "--list-steps"),
        BrowserRecorderMojo.recorderArgs(
            "/work/app", null, "Checkout", null, List.of("--list-steps")));
  }

  @Test
  void splitOnWhitespace() {
    Assertions.assertEquals(
        List.of("--from", "3", "--no-validate"),
        BrowserRecorderMojo.splitArgs("  --from \t3\n --no-validate "));
  }

  @Test
  void splitNullOrBlank() {
    Assertions.assertEquals(List.of(), BrowserRecorderMojo.splitArgs(null));
    Assertions.assertEquals(List.of(), BrowserRecorderMojo.splitArgs(" \t "));
  }

  @Test
  void recorderInJar() throws IOException {
    Path other = jar("other.jar", "io/gatling/app/Gatling.class");
    Path browser = jar("gatling-browser.jar", BrowserRecorderMojo.BROWSER_RECORDER_CLASS_FILE);
    Assertions.assertTrue(
        BrowserRecorderMojo.containsBrowserRecorder(List.of(other.toString(), browser.toString())));
  }

  @Test
  void recorderInDirectory() throws IOException {
    Path classFile =
        tempDir.resolve("classes").resolve(BrowserRecorderMojo.BROWSER_RECORDER_CLASS_FILE);
    Files.createDirectories(classFile.getParent());
    Files.createFile(classFile);
    Assertions.assertTrue(
        BrowserRecorderMojo.containsBrowserRecorder(
            List.of(tempDir.resolve("classes").toString())));
  }

  @Test
  void recorderMissing() throws IOException {
    Path other = jar("other.jar", "io/gatling/app/Gatling.class");
    Path notAJar = Files.writeString(tempDir.resolve("logback-test.xml"), "<configuration/>");
    Assertions.assertFalse(
        BrowserRecorderMojo.containsBrowserRecorder(
            List.of(
                other.toString(),
                notAJar.toString(),
                tempDir.resolve("missing").toString(),
                tempDir.toString())));
  }
}

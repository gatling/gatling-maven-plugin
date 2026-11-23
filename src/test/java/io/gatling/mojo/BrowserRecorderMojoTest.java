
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

import java.util.List;
import org.apache.maven.plugin.MojoExecutionException;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class BrowserRecorderMojoTest {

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
            "com.example"),
        BrowserRecorderMojo.recorderArgs(
            "/work/app", "https://example.com", "Checkout", "com.example", List.of()));
  }

  @Test
  void omittedUrlAndName() {
    Assertions.assertEquals(
        List.of("--project", "/work/app", "--package", "com.example", "--repair"),
        BrowserRecorderMojo.recorderArgs(
            "/work/app", null, null, "com.example", List.of("--repair")));
  }

  @Test
  void hyphenatedGroupIdSkipped() {
    Assertions.assertNull(BrowserRecorderMojo.resolvePackageName(null, "com.my-company"));
    Assertions.assertNull(BrowserRecorderMojo.resolvePackageName(null, "com.1company"));
    Assertions.assertNull(BrowserRecorderMojo.resolvePackageName(null, "com..example"));
    Assertions.assertEquals(
        List.of("--project", "/work/app"),
        BrowserRecorderMojo.recorderArgs(
            "/work/app",
            null,
            null,
            BrowserRecorderMojo.resolvePackageName(null, "com.my-company"),
            List.of()));
  }

  @Test
  void validGroupIdKept() {
    Assertions.assertEquals(
        "com.my_company.$app", BrowserRecorderMojo.resolvePackageName(null, "com.my_company.$app"));
  }

  @Test
  void explicitPackagePassedAsIs() {
    Assertions.assertEquals(
        "org.not-valid", BrowserRecorderMojo.resolvePackageName("org.not-valid", "com.example"));
  }

  @Test
  void userArgsLast() throws MojoExecutionException {
    Assertions.assertEquals(
        List.of(
            "--project",
            "/work/app",
            "--name",
            "Checkout",
            "--package",
            "com.example",
            "--package",
            "org.other",
            "--from",
            "3"),
        BrowserRecorderMojo.recorderArgs(
            "/work/app",
            null,
            "Checkout",
            "com.example",
            BrowserRecorderMojo.splitArgs("--package org.other --from 3")));
  }

  @Test
  void splitNullOrBlank() throws MojoExecutionException {
    Assertions.assertEquals(List.of(), BrowserRecorderMojo.splitArgs(null));
    Assertions.assertEquals(List.of(), BrowserRecorderMojo.splitArgs("  \t "));
  }

  @Test
  void splitOnWhitespace() throws MojoExecutionException {
    Assertions.assertEquals(
        List.of("--from", "3", "--parameterize"),
        BrowserRecorderMojo.splitArgs("  --from\t3   --parameterize "));
  }

  @Test
  void splitHonorsQuotes() throws MojoExecutionException {
    Assertions.assertEquals(
        List.of("--name", "My Checkout", "--mask", "it's secret", "--viewport", "1280x720", ""),
        BrowserRecorderMojo.splitArgs(
            "--name \"My Checkout\" --mask \"it's secret\" --view'port' 1280x720 ''"));
  }

  @Test
  void splitRejectsUnbalancedQuote() {
    Assertions.assertThrows(
        MojoExecutionException.class, () -> BrowserRecorderMojo.splitArgs("--name 'Checkout"));
  }
}

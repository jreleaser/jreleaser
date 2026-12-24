/*
 * SPDX-License-Identifier: Apache-2.0
 *
 * Copyright 2020-2026 The JReleaser authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.jreleaser.sdk.commons;

import org.jreleaser.logging.SimpleJReleaserLoggerAdapter;
import org.jreleaser.model.api.JReleaserCommand;
import org.jreleaser.model.api.JReleaserContext.Mode;
import org.jreleaser.model.internal.JReleaserContext;
import org.jreleaser.model.internal.JReleaserModel;
import org.jreleaser.model.internal.deploy.maven.GithubMavenDeployer;
import org.jreleaser.model.spi.deploy.DeployException;
import org.jreleaser.model.spi.deploy.maven.Deployable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

class AbstractMavenDeployerTest {
    @TempDir
    private Path tempDir;

    @Test
    void missingPackagingDefaultsToJar() throws IOException {
        var path = pom("""
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <modelVersion>4.0.0</modelVersion>
              <groupId>com.example</groupId>
              <artifactId>demo</artifactId>
              <version>1.0.0</version>
            </project>
            """);

        var result = AbstractMavenDeployer.DeployableCollector.parsePom(path);

        assertThat(result.packaging).isEqualTo("jar");
        assertThat(result.relocated).isFalse();
    }

    @Test
    void declaredPackagingIsRead() throws IOException {
        var path = pom("""
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <artifactId>demo</artifactId>
              <packaging>pom</packaging>
            </project>
            """);

        var result = AbstractMavenDeployer.DeployableCollector.parsePom(path);

        assertThat(result.packaging).isEqualTo("pom");
        assertThat(result.relocated).isFalse();
    }

    @Test
    void relocationIsDetected() throws IOException {
        var path = pom("""
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <artifactId>old</artifactId>
              <distributionManagement>
                <relocation>
                  <artifactId>new</artifactId>
                </relocation>
              </distributionManagement>
            </project>
            """);

        var result = AbstractMavenDeployer.DeployableCollector.parsePom(path);

        assertThat(result.packaging).isEqualTo("jar");
        assertThat(result.relocated).isTrue();
    }

    @Test
    void distributionManagementWithoutRelocationIsNotRelocated() throws IOException {
        var path = pom("""
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <artifactId>demo</artifactId>
              <distributionManagement>
                <repository>
                  <id>central</id>
                </repository>
              </distributionManagement>
            </project>
            """);

        var result = AbstractMavenDeployer.DeployableCollector.parsePom(path);

        assertThat(result.relocated).isFalse();
    }

    @Test
    void onlyDirectChildrenOfProjectAreConsidered() throws IOException {
        var path = pom("""
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <artifactId>demo</artifactId>
              <profiles>
                <profile>
                  <packaging>pom</packaging>
                </profile>
              </profiles>
            </project>
            """);

        var result = AbstractMavenDeployer.DeployableCollector.parsePom(path);

        assertThat(result.packaging).isEqualTo("jar");
    }

    // A relocation declared in a profile is not detected. That needs a fully resolved model.
    @Test
    void profileScopedRelocationIsNotDetected() throws IOException {
        var path = pom("""
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <artifactId>old</artifactId>
              <profiles>
                <profile>
                  <distributionManagement>
                    <relocation>
                      <artifactId>new</artifactId>
                    </relocation>
                  </distributionManagement>
                </profile>
              </profiles>
            </project>
            """);

        var result = AbstractMavenDeployer.DeployableCollector.parsePom(path);

        assertThat(result.relocated).isFalse();
    }

    @Test
    void dryrunDoesNotDeleteExistingPackages() throws Exception {
        var deployer = deployer(true);

        deployer.deploy("test");

        assertThat(deployer.deleteCalls).isZero();
    }

    @Test
    void existingPackagesAreDeletedWhenNotDryrun() throws Exception {
        var deployer = deployer(false);

        deployer.deploy("test");

        assertThat(deployer.deleteCalls).isEqualTo(1);
    }

    // The staging repository is empty, so that nothing is uploaded when dryrun is off.
    private RecordingMavenDeployer deployer(boolean dryrun) throws IOException {
        var model = new GithubMavenDeployer();
        model.setUrl("https://maven.pkg.github.com/acme/demo");
        model.setPassword("token");
        model.setStagingRepositories(List.of(Files.createDirectory(tempDir.resolve("staging")).toString()));

        var context = new JReleaserContext(
            new SimpleJReleaserLoggerAdapter(SimpleJReleaserLoggerAdapter.Level.WARN),
            JReleaserContext.Configurer.CLI_YAML,
            Mode.DEPLOY,
            JReleaserCommand.DEPLOY,
            new JReleaserModel(),
            tempDir,
            tempDir.resolve("settings.properties"),
            tempDir.resolve("out"),
            false,
            dryrun,
            false,
            false,
            false,
            List.of(),
            List.of());

        var deployer = new RecordingMavenDeployer(context);
        deployer.setDeployer(model);
        return deployer;
    }

    private static class RecordingMavenDeployer extends AbstractMavenDeployer<org.jreleaser.model.api.deploy.maven.GithubMavenDeployer, GithubMavenDeployer> {
        private GithubMavenDeployer deployer;
        private int deleteCalls;

        private RecordingMavenDeployer(JReleaserContext context) {
            super(context);
        }

        @Override
        public GithubMavenDeployer getDeployer() {
            return deployer;
        }

        @Override
        public void setDeployer(GithubMavenDeployer deployer) {
            this.deployer = deployer;
        }

        @Override
        public String getType() {
            return org.jreleaser.model.api.deploy.maven.GithubMavenDeployer.TYPE;
        }

        @Override
        public void deploy(String name) throws DeployException {
            deployPackages();
        }

        @Override
        protected void deleteExistingPackages(String baseUrl, String token, Set<Deployable> deployables) {
            deleteCalls++;
        }
    }

    private Path pom(String body) throws IOException {
        var path = tempDir.resolve("demo-1.0.0.pom");
        Files.writeString(path, """
            <?xml version="1.0" encoding="UTF-8"?>
            """ + body, UTF_8);
        return path;
    }
}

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
package org.jreleaser.sdk.github;

import org.jreleaser.model.internal.JReleaserContext;
import org.jreleaser.model.spi.release.User;
import org.jreleaser.sdk.commons.RestAPIException;
import org.jreleaser.test.WireMockExtension;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.Optional;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.exactly;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class GithubTest {
    @RegisterExtension
    WireMockExtension api = new WireMockExtension(options().dynamicPort().stubRequestLoggingDisabled(false));

    @ParameterizedTest
    @ValueSource(strings = {"jreleaserbot", "12345+jreleaserbot"})
    @DisplayName("Github user from private email id")
    void userFromPrivateEmailId(String username) {
        Github github = new Github(JReleaserContext.empty().asImmutable(),
            api.baseUrl(),
            "GH_TOKEN",
            10000,
            10000);
        stubFor(get(urlPathEqualTo(ApiEndpoints.GET_USER_JRELEASER))
            .willReturn(aResponse().withStatus(200).withBodyFile("gh_get_user_jreleaser.json")));

        Optional<User> user = github.findUser(username + "@users.noreply.github.com", "jreleaserbot");

        assertThat(user)
            .isNotEmpty()
            .get()
            .extracting("username", "email", "url")
            .containsExactly("jreleaserbot", username + "@users.noreply.github.com", "https://github.com/jreleaserbot");
        assertThat(user)
            .isNotEmpty()
            .get()
            .extracting(u -> u.asLink("test"))
            .isEqualTo("[test](https://github.com/jreleaserbot)");
    }

    @Test
    @DisplayName("Github user not found")
    void userNotFound() {
        Github github = new Github(JReleaserContext.empty().asImmutable(),
            api.baseUrl(),
            "GH_TOKEN",
            10000,
            10000);
        stubFor(get(urlPathEqualTo(ApiEndpoints.SEARCH_USERS))
            .willReturn(aResponse().withStatus(200).withBodyFile("gh_search_user_response_0.json")));

        Optional<User> user = github.findUser("jreleaser@example.com", "JReleaser");

        assertThat(user).isEmpty();
    }

    @Test
    @DisplayName("Github user found with Email")
    void userFoundByEmail() {
        Github github = new Github(JReleaserContext.empty().asImmutable(),
            api.baseUrl(),
            "GH_TOKEN",
            10000,
            10000);

        stubFor(get(urlPathEqualTo(ApiEndpoints.SEARCH_USERS))
            .withQueryParam("q", equalTo("jreleaserbot@example.com"))
            .withHeader("Content-Type", equalTo("application/json"))
            .withHeader("Authorization", equalTo("Bearer GH_TOKEN"))
            .willReturn(aResponse().withStatus(200).withBodyFile("gh_search_user_response_1.json")));

        Optional<User> user = github.findUser("jreleaserbot@example.com", "JReleaser");

        assertThat(user)
            .isNotEmpty()
            .get()
            .extracting("username", "email", "url")
            .containsExactly("jreleaserbot", "jreleaserbot@example.com", "https://github.com/jreleaserbot");
        assertThat(user)
            .isNotEmpty()
            .get()
            .extracting(u -> u.asLink("test"))
            .isEqualTo("[test](https://github.com/jreleaserbot)");
    }

    @Test
    @DisplayName("Github tag deletion - Success")
    void tagDeletion_Success() {
        Github github = new Github(JReleaserContext.empty().asImmutable(),
            api.baseUrl(),
            "GH_TOKEN",
            10000,
            10000);

        stubFor(delete(urlPathEqualTo(ApiEndpoints.DELETE_TAG))
            .withHeader("Authorization", equalTo("Bearer GH_TOKEN"))
            .willReturn(aResponse().withStatus(204)));

        RestAPIException restAPIException = catchThrowableOfType(RestAPIException.class, () -> github.deleteTag("jreleaserbot", "tests", "test-tag"));
        assertThat(restAPIException).isNull();
        verify(exactly(1), deleteRequestedFor(urlPathEqualTo(ApiEndpoints.DELETE_TAG))
            .withHeader("Authorization", equalTo("Bearer GH_TOKEN")));
    }

    @Test
    @DisplayName("Github tag deletion - NotFound")
    void tagDeletion_NotFound() {
        Github github = new Github(JReleaserContext.empty().asImmutable(),
            api.baseUrl(),
            "GH_TOKEN",
            10000,
            10000);

        stubFor(delete(urlPathEqualTo(ApiEndpoints.DELETE_TAG))
            .withHeader("Authorization", equalTo("Bearer GH_TOKEN"))
            .willReturn(aResponse().withStatus(404)));

        RestAPIException restAPIException = catchThrowableOfType(RestAPIException.class, () -> github.deleteTag("jreleaserbot", "tests", "test-tag"));
        assertThat(restAPIException).isNull();
        verify(deleteRequestedFor(urlPathEqualTo(ApiEndpoints.DELETE_TAG))
            .withHeader("Authorization", equalTo("Bearer GH_TOKEN")));
    }

    private Github packagesClient() {
        return new Github(JReleaserContext.empty().asImmutable(),
            api.baseUrl(),
            "GH_TOKEN",
            10000,
            10000);
    }

    private void stubPackageVersions(String body) {
        stubFor(get(urlPathEqualTo(ApiEndpoints.PACKAGE_VERSIONS))
            .willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/json")
                .withBody(body)));
    }

    @Test
    @DisplayName("Github package cleanup keeps a single unrelated version")
    void packageCleanup_singleUnrelatedVersion() throws IOException {
        stubPackageVersions("[{\"id\": \"11\", \"name\": \"1.0.0\"}]");

        packagesClient().deleteExistingPackageVersion("maven", ApiEndpoints.PACKAGE_NAME, "1.1.0-SNAPSHOT");

        verify(exactly(0), deleteRequestedFor(anyUrl()));
    }

    @Test
    @DisplayName("Github package cleanup deletes the package when its only version matches")
    void packageCleanup_singleMatchingVersion() throws IOException {
        stubPackageVersions("[{\"id\": \"11\", \"name\": \"1.1.0-SNAPSHOT\"}]");
        stubFor(delete(urlEqualTo(ApiEndpoints.PACKAGE))
            .willReturn(aResponse().withStatus(204)));

        packagesClient().deleteExistingPackageVersion("maven", ApiEndpoints.PACKAGE_NAME, "1.1.0-SNAPSHOT");

        verify(exactly(1), deleteRequestedFor(urlEqualTo(ApiEndpoints.PACKAGE)));
    }

    @Test
    @DisplayName("Github package cleanup deletes only the matching version by id")
    void packageCleanup_multipleVersions() throws IOException {
        stubPackageVersions("[{\"id\": \"11\", \"name\": \"1.0.0\"}, {\"id\": \"22\", \"name\": \"1.1.0-SNAPSHOT\"}]");
        stubFor(delete(urlEqualTo(ApiEndpoints.PACKAGE + "/versions/22"))
            .willReturn(aResponse().withStatus(204)));

        packagesClient().deleteExistingPackageVersion("maven", ApiEndpoints.PACKAGE_NAME, "1.1.0-SNAPSHOT");

        verify(exactly(1), deleteRequestedFor(urlEqualTo(ApiEndpoints.PACKAGE + "/versions/22")));
        verify(exactly(1), deleteRequestedFor(anyUrl()));
    }

    @Test
    @DisplayName("Github package cleanup does nothing when no version matches")
    void packageCleanup_noMatchingVersion() throws IOException {
        stubPackageVersions("[{\"id\": \"11\", \"name\": \"1.0.0\"}, {\"id\": \"12\", \"name\": \"1.0.1\"}]");

        packagesClient().deleteExistingPackageVersion("maven", ApiEndpoints.PACKAGE_NAME, "1.1.0-SNAPSHOT");

        verify(exactly(0), deleteRequestedFor(anyUrl()));
    }
}

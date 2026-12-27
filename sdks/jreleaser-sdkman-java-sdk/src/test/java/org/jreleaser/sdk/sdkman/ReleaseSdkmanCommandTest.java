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
package org.jreleaser.sdk.sdkman;

import org.jreleaser.model.internal.JReleaserContext;
import org.jreleaser.sdk.sdkman.api.Version;
import org.jreleaser.test.WireMockExtension;
import org.jreleaser.util.Algorithm;
import org.jreleaser.util.ChecksumUtils;
import org.jreleaser.util.CollectionUtils;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.unauthorized;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.jreleaser.model.api.packagers.SdkmanPackager.PLATFORM_LINUX_X64;
import static org.jreleaser.model.api.packagers.SdkmanPackager.PLATFORM_MAC_X64;
import static org.jreleaser.model.api.packagers.SdkmanPackager.PLATFORM_WINDOWS_X64;

class ReleaseSdkmanCommandTest {
    private static final String TOKEN = "ABCDEF1234567890";
    private static final String UNIVERSAL = "universal";
    private static final String STABLE = "stable";
    public static final String CANDIDATE = "jreleaser";

    @RegisterExtension
    WireMockExtension api = new WireMockExtension(options().dynamicPort());

    @Test
    void testLoginWithWrongUsername() throws IOException {
        // testing for non-matching password, and non-matching candidate
        // using stubs results in the same test setup

        // given:
        stubFor(post(urlEqualTo(ApiEndpoints.LOGIN_ENDPOINT))
            .willReturn(unauthorized()));

        Map<String, Version> versions = new LinkedHashMap<>();
        Version version = createVersionFor("1.0.0");
        versions.put(version.getPlatform(), version);

        ReleaseSdkmanCommand command = ReleaseSdkmanCommand
            .builder(JReleaserContext.empty().asImmutable())
            .apiHost(api.baseUrl())
            .username("USERNAME_XYZ")
            .password("PASSWORD")
            .versions(versions)
            .connectTimeout(20)
            .readTimeout(60)
            .dryrun(false)
            .build();

        // when:
        Assertions.assertThrows(SdkmanException.class, command::execute);

        // then:
        verify(1, postRequestedFor(urlEqualTo(ApiEndpoints.LOGIN_ENDPOINT)));
    }

    @Test
    void testSingleUniversalRelease() throws IOException, SdkmanException {
        // given:
        stubFor(post(urlEqualTo(ApiEndpoints.LOGIN_ENDPOINT))
            .willReturn(okJson("{\"token\":\"" + TOKEN + "\"}")));
        stubFor(post(urlEqualTo(ApiEndpoints.VERSIONS_ENDPOINT))
            .willReturn(okJson("{}")));

        Map<String, Version> versions = new LinkedHashMap<>();
        Version version = createVersionFor("1.0.0");
        versions.put(version.getPlatform(), version);

        ReleaseSdkmanCommand command = ReleaseSdkmanCommand
            .builder(JReleaserContext.empty().asImmutable())
            .apiHost(api.baseUrl())
            .username("USERNAME")
            .password("PASSWORD")
            .versions(versions)
            .connectTimeout(20)
            .readTimeout(60)
            .dryrun(false)
            .build();

        // when:
        command.execute();

        // then:
        Stubs.verifyPost(ApiEndpoints.VERSIONS_ENDPOINT, "{\n" +
            "   \"candidate\": \"" + version.getCandidate() + "\",\n" +
            "   \"version\": \"" + version.getVersion() + "\",\n" +
            "   \"platform\": \"" + version.getPlatform() + "\",\n" +
            "   \"url\": \"" + version.getUrl() + "\",\n" +
            "   \"sha256sum\": \"" + version.getSha256sum() + "\",\n" +
            "   \"sha512sum\": \"" + version.getSha512sum() + "\",\n" +
            "   \"tags\": [\"stable\"]\n" +
            "}");

        verify(1, postRequestedFor(urlEqualTo(ApiEndpoints.LOGIN_ENDPOINT)));
        verify(1, postRequestedFor(urlEqualTo(ApiEndpoints.VERSIONS_ENDPOINT)));
    }

    @Test
    void testMultiplePlatformRelease() throws IOException, SdkmanException {
        // given:
        stubFor(post(urlEqualTo(ApiEndpoints.LOGIN_ENDPOINT))
            .willReturn(okJson("{\"token\":\"" + TOKEN + "\"}")));
        stubFor(post(urlEqualTo(ApiEndpoints.VERSIONS_ENDPOINT))
            .willReturn(okJson("{}")));

        Map<String, Version> versions = new LinkedHashMap<>();
        for (String platform : new String[]{PLATFORM_MAC_X64, PLATFORM_LINUX_X64, PLATFORM_WINDOWS_X64}) {
            versions.put(platform, createVersionFor("1.0.0", platform));
        }

        ReleaseSdkmanCommand command = ReleaseSdkmanCommand
            .builder(JReleaserContext.empty().asImmutable())
            .apiHost(api.baseUrl())
            .username("USERNAME")
            .password("PASSWORD")
            .versions(versions)
            .connectTimeout(20)
            .readTimeout(60)
            .dryrun(false)
            .build();

        // when:
        command.execute();

        // then:
        for (String platform : new String[]{PLATFORM_MAC_X64, PLATFORM_LINUX_X64, PLATFORM_WINDOWS_X64}) {
            Version version = versions.get(platform);
            Stubs.verifyPost(ApiEndpoints.VERSIONS_ENDPOINT, "{\n" +
                "   \"candidate\": \"" + version.getCandidate() + "\",\n" +
                "   \"version\": \"" + version.getVersion() + "\",\n" +
                "   \"platform\": \"" + version.getPlatform() + "\",\n" +
                "   \"url\": \"" + version.getUrl() + "\",\n" +
                "   \"sha256sum\": \"" + version.getSha256sum() + "\",\n" +
                "   \"sha512sum\": \"" + version.getSha512sum() + "\",\n" +
                "   \"tags\": [\"stable\"]\n" +
                "}");
        }

        verify(1, postRequestedFor(urlEqualTo(ApiEndpoints.LOGIN_ENDPOINT)));
        verify(3, postRequestedFor(urlEqualTo(ApiEndpoints.VERSIONS_ENDPOINT)));
    }

    @Test
    void testExpiredToken() throws IOException, SdkmanException {
        // given:
        stubFor(post(urlEqualTo(ApiEndpoints.LOGIN_ENDPOINT))
            .willReturn(okJson("{\"token\":\"" + TOKEN + "\"}")));
        stubFor(post(urlEqualTo(ApiEndpoints.VERSIONS_ENDPOINT))
            .willReturn(unauthorized()));

        Map<String, Version> versions = new LinkedHashMap<>();
        Version version = createVersionFor("1.0.0");
        versions.put(version.getPlatform(), version);

        ReleaseSdkmanCommand command = ReleaseSdkmanCommand
            .builder(JReleaserContext.empty().asImmutable())
            .apiHost(api.baseUrl())
            .username("USERNAME")
            .password("PASSWORD")
            .versions(versions)
            .connectTimeout(20)
            .readTimeout(60)
            .dryrun(false)
            .build();

        // when:
        Assertions.assertThrows(SdkmanException.class, command::execute);

        // then:
        verify(2, postRequestedFor(urlEqualTo(ApiEndpoints.LOGIN_ENDPOINT)));
        verify(2, postRequestedFor(urlEqualTo(ApiEndpoints.VERSIONS_ENDPOINT)));
    }

    private static Version createVersionFor(String versionNumber) throws IOException {
        return createVersionFor(versionNumber, UNIVERSAL);
    }

    private static Version createVersionFor(String versionNumber, String platform) throws IOException {
        String url = "https://host/jreleaser-" + versionNumber + (UNIVERSAL.equals(platform) ? "" : "-" + platform) + ".zip";
        String sha256 = ChecksumUtils.checksum(Algorithm.SHA_256, url.getBytes());
        String sha512 = ChecksumUtils.checksum(Algorithm.SHA_512, url.getBytes());

        return Version.of(
            CANDIDATE,
            versionNumber,
            platform,
            url,
            sha256,
            sha512,
            CollectionUtils.setOf(STABLE)
        );
    }
}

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
package org.jreleaser.model.api.packagers;

import org.jreleaser.model.Sdkman;
import org.jreleaser.model.api.common.TimeoutAware;

import java.util.LinkedHashSet;
import java.util.Set;

import static org.jreleaser.util.StringUtils.isNotBlank;
import static org.jreleaser.util.StringUtils.requireNonBlank;

/**
 * @author Andres Almiray
 * @since 0.6.0
 */
public interface SdkmanPackager extends Packager, TimeoutAware {
    String PLATFORM_UNIVERSAL = "UNIVERSAL";
    String PLATFORM_MAC_ARM64 = "MAC_ARM64";
    String PLATFORM_MAC_X64 = "MAC_X64";
    String PLATFORM_LINUX_X32 = "LINUX_X32";
    String PLATFORM_LINUX_X64 = "LINUX_X64";
    String PLATFORM_LINUX_ARM32HF = "LINUX_ARM32HF";
    String PLATFORM_LINUX_ARM64 = "LINUX_ARM64";
    String PLATFORM_WINDOWS_X64 = "WINDOWS_X64";
    String SDKMAN_USERNAME = "SDKMAN_USERNAME";
    String SDKMAN_PASSWORD = "SDKMAN_PASSWORD";
    String TYPE = "sdkman";
    String SKIP_SDKMAN = "skipSdkman";

    String getCandidate();

    @Deprecated
    String getReleaseNotesUrl();

    @Deprecated
    Sdkman.Command getCommand();

    @Deprecated
    String getConsumerKey();

    @Deprecated
    String getConsumerToken();

    String getUsername();

    String getPassword();

    boolean isPublished();

    class Version {
        private String candidate;
        private String version;
        private String platform = PLATFORM_UNIVERSAL;
        private String url;
        private Set<String> tags = new LinkedHashSet<>();
        private String sha256sum;
        private String sha512sum;

        public String getCandidate() {
            return candidate;
        }

        public void setCandidate(String candidate) {
            this.candidate = candidate;
        }

        public String getVersion() {
            return version;
        }

        public void setVersion(String version) {
            this.version = version;
        }

        public String getPlatform() {
            return platform;
        }

        public void setPlatform(String platform) {
            this.platform = platform;
        }

        public String getUrl() {
            return url;
        }

        public void setUrl(String url) {
            this.url = url;
        }

        public Set<String> getTags() {
            return tags;
        }

        public void setTags(Set<String> tags) {
            this.tags = tags;
        }

        public String getSha256sum() {
            return sha256sum;
        }

        public void setSha256sum(String sha256sum) {
            this.sha256sum = sha256sum;
        }

        public String getSha512sum() {
            return sha512sum;
        }

        public void setSha512sum(String sha512sum) {
            this.sha512sum = sha512sum;
        }

        @Override
        public String toString() {
            return "Version[" +
                "candidate='" + candidate + '\'' +
                ", version='" + version + '\'' +
                ", platform='" + platform + '\'' +
                ", url='" + url + '\'' +
                ", sha256sum='" + sha256sum + '\'' +
                ", sha512sum='" + sha512sum + '\'' +
                ", tags='" + tags + '\'' +
                ']';
        }

        public static Version of(String candidate,
                                 String version,
                                 String platform,
                                 String url,
                                 String sha256sum,
                                 String sha512sum,
                                 Set<String> tags) {
            Version o = new Version();
            o.candidate = requireNonBlank(candidate, "'candidate' must not be blank").trim();
            o.version = requireNonBlank(version, "'version' must not be blank").trim();
            o.platform = isNotBlank(platform) ? platform.trim() : "UNIVERSAL";
            o.url = requireNonBlank(url, "'url' must not be blank").trim();
            o.sha256sum = requireNonBlank(sha256sum, "'sha256sum' must not be blank").trim();
            o.sha512sum = requireNonBlank(sha512sum, "'sha512sum' must not be blank").trim();
            if (null != tags) o.tags.addAll(tags);
            return o;
        }
    }
}

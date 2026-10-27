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

import org.jreleaser.model.api.JReleaserContext;
import org.jreleaser.sdk.sdkman.api.Version;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.jreleaser.util.StringUtils.isBlank;
import static org.jreleaser.util.StringUtils.requireNonBlank;

/**
 * @author Andres Almiray
 * @since 0.1.0
 */
public class ReleaseSdkmanCommand extends AbstractSdkmanCommand {
    private final Map<String, Version> versions = new LinkedHashMap<>();

    private ReleaseSdkmanCommand(JReleaserContext context,
                                 String apiHost,
                                 int connectTimeout,
                                 int readTimeout,
                                 String username,
                                 String password,
                                 boolean dryrun,
                                 Map<String, Version> versions) {
        super(context, apiHost, connectTimeout, readTimeout, username, password, dryrun);
        this.versions.putAll(versions);
    }

    @Override
    public void execute() throws SdkmanException {
        sdkman.release(versions);
    }

    public static Builder builder(JReleaserContext context) {
        return new Builder(context);
    }

    public static class Builder extends AbstractSdkmanCommand.Builder<Builder> {
        private final Map<String, Version> versions = new LinkedHashMap<>();
        private String url;

        protected Builder(JReleaserContext context) {
            super(context);
        }

        /**
         * The URL from where the candidate version can be downloaded
         */
        public Builder url(String url) {
            this.url = url;
            return this;
        }

        public Builder versions(Map<String, Version> versions) {
            this.versions.putAll(versions);
            return this;
        }

        public ReleaseSdkmanCommand build() {
            requireNonBlank(apiHost(), "'apiHost' must not be blank");
            requireNonBlank(username, "'username' must not be blank");
            requireNonBlank(password, "'password' must not be blank");

            // url is required if platforms is empty
            if ((versions.isEmpty()) && isBlank(url)) {
                throw new IllegalArgumentException("Missing url");
            }

            return new ReleaseSdkmanCommand(
                context,
                apiHost(),
                connectTimeout,
                readTimeout,
                username,
                password,
                dryrun,
                versions);
        }
    }
}

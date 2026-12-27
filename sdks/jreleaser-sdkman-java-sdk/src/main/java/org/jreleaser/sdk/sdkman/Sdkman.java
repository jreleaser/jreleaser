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

import feign.jackson.JacksonEncoder;
import org.jreleaser.bundle.RB;
import org.jreleaser.model.JReleaserVersion;
import org.jreleaser.model.api.JReleaserContext;
import org.jreleaser.sdk.commons.ClientUtils;
import org.jreleaser.sdk.sdkman.api.SdkmanStateAPI;
import org.jreleaser.sdk.sdkman.api.Token;
import org.jreleaser.sdk.sdkman.api.Vendor;
import org.jreleaser.sdk.sdkman.api.Version;

import java.util.Map;
import java.util.concurrent.Callable;

import static java.util.Objects.requireNonNull;
import static org.jreleaser.util.StringUtils.isNotBlank;
import static org.jreleaser.util.StringUtils.requireNonBlank;

/**
 * @author Andres Almiray
 * @since 0.1.0
 */
public class Sdkman {
    private final JReleaserContext context;
    private final String apiHost;
    private final String username;
    private final String password;
    private final int connectTimeout;
    private final int readTimeout;
    private final boolean dryrun;
    private SdkmanStateAPI api;

    public Sdkman(JReleaserContext context,
                  String apiHost,
                  int connectTimeout,
                  int readTimeout,
                  String username,
                  String password,
                  boolean dryrun) {
        this.context = requireNonNull(context, "'context' must not be null");
        this.apiHost = requireNonBlank(apiHost, "'apiHost' must not be blank");
        this.username = requireNonBlank(username, "'username' must not be blank");
        this.password = requireNonBlank(password, "'password' must not be blank");

        this.dryrun = dryrun;
        this.connectTimeout = connectTimeout;
        this.readTimeout = readTimeout;

        this.api = createStateAPI(context, apiHost, connectTimeout, readTimeout, null);
        this.context.getLogger().debug(RB.$("workflow.dryrun"), dryrun);
    }

    private static SdkmanStateAPI createStateAPI(JReleaserContext context, String apiHost, int connectTimeout, int readTimeout, String token) {
        return ClientUtils.builder(context, connectTimeout, readTimeout)
            .encoder(new JacksonEncoder())
            .requestInterceptor(template -> {
                template.header("User-Agent", "JReleaser/" + JReleaserVersion.getPlainVersion());
                template.header("Content-Type", "application/json");
                template.header("Accept", "application/json");
                if (isNotBlank(token)) {
                    template.header("Authorization", "Bearer " + token);
                }
            })
            .errorDecoder((methodKey, response) -> new RestAPIException(response.request(), response.status(), response.reason(), response.headers()))
            .target(SdkmanStateAPI.class, apiHost);
    }

    public void login() throws SdkmanException {
        try {
            Vendor payload = Vendor.of(username, password);
            context.getLogger().debug("sdkman.login");
            Token token = wrap(() -> api.login(payload));
            this.api = createStateAPI(context, apiHost, connectTimeout, readTimeout, token.getToken());
        } catch (RestAPIException e) {
            throw new SdkmanException(RB.$("sdk.operation.failed", "Sdkman"), e);
        }
    }

    public void release(Map<String, Version> versions) throws SdkmanException {
        int unauthorized = 0;

        if (!dryrun) {
            login();
        }

        for (Map.Entry<String, Version> entry : versions.entrySet()) {
            boolean authFailure = false;

            Version payload = Version.of(
                entry.getValue().getCandidate(),
                entry.getValue().getVersion(),
                entry.getValue().getPlatform(),
                entry.getValue().getUrl(),
                entry.getValue().getSha256sum(),
                entry.getValue().getSha512sum(),
                entry.getValue().getTags());

            if (dryrun) {
                context.getLogger().info("sdkman.release: " + payload);
                continue;
            }

            RestAPIException latestException = null;

            try {
                context.getLogger().debug("sdkman.release: " + payload);
                wrap(() -> api.release(payload));
            } catch (RestAPIException e) {
                unauthorized++;
                authFailure = true;
            }

            if (!authFailure) {
                continue;
            }

            if (unauthorized < 2) {
                login();
            }
            try {
                context.getLogger().debug("sdkman.release: " + payload);
                wrap(() -> api.release(payload));
            } catch (RestAPIException e) {
                unauthorized++;
                latestException = e;
            }

            if (unauthorized >= 2) {
                throw new SdkmanException(RB.$("sdk.operation.failed", "Sdkman"), latestException);
            }
        }
    }

    private void wrap(Runnable runnable) throws RestAPIException, SdkmanException {
        try {
            if (!dryrun) runnable.run();
        } catch (RestAPIException e) {
            throw e;
        } catch (Exception e) {
            context.getLogger().trace(e);
            throw new SdkmanException(RB.$("sdk.operation.failed", "Sdkman"), e);
        }
    }

    private <T> T wrap(Callable<T> callable) throws RestAPIException, SdkmanException {
        try {
            if (!dryrun) return callable.call();
        } catch (RestAPIException e) {
            throw e;
        } catch (Exception e) {
            context.getLogger().trace(e);
            throw new SdkmanException(RB.$("sdk.operation.failed", "Sdkman"), e);
        }

        return null;
    }
}

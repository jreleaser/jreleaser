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
package org.jreleaser.model.internal.validation.announce;

import org.jreleaser.bundle.RB;
import org.jreleaser.model.Active;
import org.jreleaser.model.internal.JReleaserContext;
import org.jreleaser.model.internal.announce.SdkmanAnnouncer;
import org.jreleaser.util.Errors;

import static org.jreleaser.model.Constants.MAGIC_SET;

/**
 * @author Andres Almiray
 * @since 0.1.0
 */
public final class SdkmanAnnouncerValidator {
    private SdkmanAnnouncerValidator() {
        // noop
    }

    public static void validateSdkmanAnnouncer(JReleaserContext context, SdkmanAnnouncer announcer, Errors errors) {
        context.getLogger().debug("announce.sdkman");
        // activate if there are any active distributions with Sdkman packager enabled
        context.getModel().getActiveDistributions().stream()
            .filter(d -> d.getSdkman().isEnabled())
            .findFirst()
            .ifPresent(distribution -> announcer.setActive(Active.ALWAYS));

        if (!announcer.resolveEnabledWithSnapshot(context.getModel().getProject())) {
            context.getLogger().debug(RB.$("validation.disabled"));
            return;
        }
        if (!context.getModel().getRelease().getReleaser().isReleaseSupported()) {
            context.getLogger().debug(RB.$("validation.disabled.release"));
            announcer.disable();
            return;
        }

        Boolean set = (Boolean) announcer.getExtraProperties().get(MAGIC_SET);
        if (null != set && set) {
            context.getLogger().debug(RB.$("validation.disabled"));
            announcer.disable();
            return;
        }

        context.getLogger().warn(RB.$("validation_sdkman_announcer_disabled"));
        announcer.disable();
    }
}
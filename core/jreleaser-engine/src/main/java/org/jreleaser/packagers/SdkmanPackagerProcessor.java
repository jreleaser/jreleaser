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
package org.jreleaser.packagers;

import org.jreleaser.bundle.RB;
import org.jreleaser.engine.checksum.Checksum;
import org.jreleaser.model.Sdkman;
import org.jreleaser.model.internal.JReleaserContext;
import org.jreleaser.model.internal.common.Artifact;
import org.jreleaser.model.internal.distributions.Distribution;
import org.jreleaser.model.internal.packagers.SdkmanPackager;
import org.jreleaser.model.internal.util.Artifacts;
import org.jreleaser.model.spi.packagers.PackagerProcessingException;
import org.jreleaser.mustache.TemplateContext;
import org.jreleaser.sdk.sdkman.ReleaseSdkmanCommand;
import org.jreleaser.sdk.sdkman.SdkmanException;
import org.jreleaser.sdk.sdkman.api.Version;
import org.jreleaser.util.Algorithm;
import org.jreleaser.util.PlatformUtils;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.jreleaser.model.Constants.KEY_SDKMAN_CANDIDATE;
import static org.jreleaser.model.api.packagers.SdkmanPackager.PLATFORM_LINUX_ARM32HF;
import static org.jreleaser.model.api.packagers.SdkmanPackager.PLATFORM_LINUX_ARM64;
import static org.jreleaser.model.api.packagers.SdkmanPackager.PLATFORM_LINUX_X32;
import static org.jreleaser.model.api.packagers.SdkmanPackager.PLATFORM_LINUX_X64;
import static org.jreleaser.model.api.packagers.SdkmanPackager.PLATFORM_MAC_ARM64;
import static org.jreleaser.model.api.packagers.SdkmanPackager.PLATFORM_MAC_X64;
import static org.jreleaser.model.api.packagers.SdkmanPackager.PLATFORM_UNIVERSAL;
import static org.jreleaser.model.api.packagers.SdkmanPackager.PLATFORM_WINDOWS_X64;
import static org.jreleaser.model.api.packagers.SdkmanPackager.SKIP_SDKMAN;
import static org.jreleaser.util.FileType.ZIP;
import static org.jreleaser.util.StringUtils.isBlank;
import static org.jreleaser.util.StringUtils.isNotBlank;
import static org.jreleaser.util.StringUtils.isTrue;

/**
 * @author Andres Almiray
 * @since 0.6.0
 */
public class SdkmanPackagerProcessor extends AbstractPackagerProcessor<SdkmanPackager> {
    public static final String LATEST = "latest";
    public static final String STABLE = "stable";

    public SdkmanPackagerProcessor(JReleaserContext context) {
        super(context);
    }

    @Override
    protected void doPrepareDistribution(Distribution distribution, TemplateContext props) throws PackagerProcessingException {
        // noop
    }

    @Override
    protected void doPackageDistribution(Distribution distribution, TemplateContext props) throws PackagerProcessingException {
        // noop
    }

    @Override
    protected void doPublishDistribution(Distribution distribution, TemplateContext props) throws PackagerProcessingException {
        if (packager.isSkipPublishing()) {
            context.getLogger().info(RB.$("packager.skip.publishing"));
            return;
        }

        SdkmanPackager sdkman = distribution.getSdkman();

        Map<String, org.jreleaser.model.api.packagers.SdkmanPackager.Version> versions = new LinkedHashMap<>();
        // collect artifacts by supported SDKMAN! platform
        collectArtifacts(context, distribution, versions);

        try {
            String candidate = isNotBlank(sdkman.getCandidate()) ? sdkman.getCandidate().trim() : context.getModel().getProject().getName();

            context.getLogger().info(RB.$("sdkman.publish"), candidate);
            ReleaseSdkmanCommand.builder(context.asImmutable())
                .connectTimeout(sdkman.getConnectTimeout())
                .readTimeout(sdkman.getReadTimeout())
                .username(context.isDryrun() ? "**UNDEFINED**" : sdkman.getUsername())
                .password(context.isDryrun() ? "**UNDEFINED**" : sdkman.getPassword())
                .versions(convert(versions))
                .dryrun(context.isDryrun())
                .build()
                .execute();
        } catch (SdkmanException e) {
            throw new PackagerProcessingException(e);
        }
    }

    private Map<String, Version> convert(Map<String, org.jreleaser.model.api.packagers.SdkmanPackager.Version> versions) {
        return versions.entrySet().stream()
            .collect(Collectors.toMap(
                Map.Entry::getKey,
                e -> Version.of(
                    e.getValue().getCandidate(),
                    e.getValue().getVersion(),
                    e.getValue().getPlatform(),
                    e.getValue().getUrl(),
                    e.getValue().getSha256sum(),
                    e.getValue().getSha512sum(),
                    e.getValue().getTags()
                )));
    }

    @Override
    protected void fillPackagerProperties(TemplateContext props, Distribution distribution) {
        props.set(KEY_SDKMAN_CANDIDATE, packager.getCandidate());
    }

    private void collectArtifacts(JReleaserContext context, Distribution distribution, Map<String, org.jreleaser.model.api.packagers.SdkmanPackager.Version> versions) {
        for (Artifact artifact : distribution.getArtifacts()) {
            if (!artifact.isActiveAndSelected()) continue;
            // only zips are supported
            if (!artifact.getPath().endsWith(ZIP.extension())) {
                context.getLogger().debug(RB.$("sdkman.no.artifacts.match"),
                    artifact.getEffectivePath(context, distribution).getFileName());
                continue;
            }

            if (isTrue(artifact.getExtraProperties().get(SKIP_SDKMAN))) {
                context.getLogger().debug(RB.$("sdkman.artifact.explicit.skip"),
                    artifact.getEffectivePath(context, distribution).getFileName());
                continue;
            }

            if (artifact.isOptional(context) && !artifact.resolvedPathExists()) {
                context.getLogger().debug(RB.$("sdkman.artifact.optional"),
                    artifact.getEffectivePath(context, distribution).getFileName());
                continue;
            }

            String platform = mapPlatform(artifact.getPlatform());
            if (isBlank(platform)) {
                context.getLogger().warn(RB.$("sdkman.platform.unsupported"), artifact.getPlatform());
                continue;
            }

            String url = artifactUrl(context, distribution, artifact);
            if (versions.containsKey(platform)) {
                context.getLogger().warn(RB.$("sdkman.platform.replacement"), platform, url, versions.get(platform));
            }

            Set<String> tags = new LinkedHashSet<>();
            if (context.getModel().getRelease().getReleaser().isPrerelease() ||
                Sdkman.Command.MAJOR.equals(packager.getCommand())) {
                tags.add(LATEST);
                tags.add(STABLE);
            }

            // TODO: major releases should not get "latest" automatically.
            // Rather, check the candidate version is greater than the latest

            versions.put(platform, org.jreleaser.model.api.packagers.SdkmanPackager.Version.of(
                packager.getCandidate(),
                context.getModel().getProject().getResolvedVersion(),
                platform,
                url,
                Checksum.readHash(context, Algorithm.SHA_256, artifact),
                Checksum.readHash(context, Algorithm.SHA_512, artifact),
                tags
            ));
        }
    }

    private static String mapPlatform(String platform) {
        if (isBlank(platform)) {
            return PLATFORM_UNIVERSAL;
        }
        if (PlatformUtils.isMac(platform) || platform.contains("mac")) {
            return PlatformUtils.isArm(platform) ? PLATFORM_MAC_ARM64 : PLATFORM_MAC_X64;
        } else if (PlatformUtils.isWindows(platform)) {
            return PLATFORM_WINDOWS_X64;
        } else if (PlatformUtils.isLinux(platform)) {
            if (PlatformUtils.isIntel32(platform)) return PLATFORM_LINUX_X32;
            if (PlatformUtils.isIntel64(platform)) return PLATFORM_LINUX_X64;
            if (PlatformUtils.isArm32(platform)) return PLATFORM_LINUX_ARM32HF;
            if (PlatformUtils.isArm64(platform)) return PLATFORM_LINUX_ARM64;
            return PLATFORM_LINUX_X32;
        }

        return null;
    }

    private static String artifactUrl(JReleaserContext context, Distribution distribution, Artifact artifact) {
        return Artifacts.resolveDownloadUrl(context, org.jreleaser.model.api.packagers.SdkmanPackager.TYPE, distribution, artifact);
    }
}

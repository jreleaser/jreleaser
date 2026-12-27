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

public class ApiEndpoints {
    public static final String SEARCH_USERS = "/search/users";
    public static final String GET_USER_JRELEASER = "/users/jreleaserbot";
    public static final String DELETE_TAG = "/repos/jreleaserbot/tests/git/refs/tags/test-tag";
    public static final String PACKAGE_NAME = "org.example.demo";
    public static final String PACKAGE = "/user/packages/maven/" + PACKAGE_NAME;
    public static final String PACKAGE_VERSIONS = PACKAGE + "/versions";
}

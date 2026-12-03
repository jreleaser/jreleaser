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
package org.jreleaser.mustache;

import java.nio.file.Path;
import java.nio.file.Paths;

public class Basedir {
    private static class MyThreadLocal extends ThreadLocal<Path> {
        private Path path;

        @Override
        public void set(Path value) {
            this.path = value;
        }

        @Override
        public Path get() {
            return path;
        }
    }

    private final static MyThreadLocal LOCAL = new MyThreadLocal();

    public static void set(Path value) {
        LOCAL.set(value);
    }

    public static Path relativize(Path other) {
        return LOCAL.get().toAbsolutePath().relativize(other.toAbsolutePath()).normalize();
    }

    public static boolean isChild(Path other) {
        Path local = LOCAL.get();
        Path absolute = other.isAbsolute()? other : Paths.get(local.toAbsolutePath().toString(), other.toString());
        return absolute.normalize().startsWith(local);
    }
}

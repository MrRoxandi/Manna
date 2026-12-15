// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.plugin;

import io.papermc.paper.plugin.loader.PluginClasspathBuilder;
import io.papermc.paper.plugin.loader.PluginLoader;
import io.papermc.paper.plugin.loader.library.impl.MavenLibraryResolver;
import java.util.List;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.repository.RemoteRepository;

/**
 * Supplies the runtime libraries to the plugin classloader.
 *
 * <p>Written in Java on purpose: Paper runs the loader before the plugin libraries are on the
 * classpath, so the Kotlin stdlib itself is not available here yet.
 */
public final class MannaPluginLoader implements PluginLoader {
    private static final List<String> LIBRARIES =
            List.of(
                    "org.jetbrains.kotlin:kotlin-stdlib:2.5.0",
                    "org.jetbrains.exposed:exposed-core:1.6.1",
                    "org.jetbrains.exposed:exposed-jdbc:1.6.1",
                    "com.zaxxer:HikariCP:7.1.0",
                    "org.xerial:sqlite-jdbc:3.55.0.0",
                    "org.mariadb.jdbc:mariadb-java-client:4.0.0",
                    "org.postgresql:postgresql:42.7.15",
                    "org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.11.0",
                    "com.github.shynixn.mccoroutine:mccoroutine-folia-api:2.23.0",
                    "com.github.shynixn.mccoroutine:mccoroutine-folia-core:2.23.0");

    @Override
    public void classloader(final PluginClasspathBuilder classpathBuilder) {
        final MavenLibraryResolver resolver = new MavenLibraryResolver();
        resolver.addRepository(
                new RemoteRepository.Builder(
                                "central", "default", MavenLibraryResolver.MAVEN_CENTRAL_DEFAULT_MIRROR)
                        .build());
        for (final String library : LIBRARIES) {
            resolver.addDependency(new Dependency(new DefaultArtifact(library), null));
        }
        classpathBuilder.addLibrary(resolver);
    }
}

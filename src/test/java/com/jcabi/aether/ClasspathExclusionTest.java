/**
 * Copyright (c) 2012-2017, jcabi.com
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met: 1) Redistributions of source code must retain the above
 * copyright notice, this list of conditions and the following
 * disclaimer. 2) Redistributions in binary form must reproduce the above
 * copyright notice, this list of conditions and the following
 * disclaimer in the documentation and/or other materials provided
 * with the distribution. 3) Neither the name of the jcabi.com nor
 * the names of its contributors may be used to endorse or promote
 * products derived from this software without specific prior written
 * permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT
 * NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND
 * FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL
 * THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT,
 * INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION)
 * HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT,
 * STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED
 * OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jcabi.aether;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.apache.maven.model.Dependency;
import org.apache.maven.model.Exclusion;
import org.apache.maven.project.MavenProject;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.sonatype.aether.repository.RemoteRepository;
import org.sonatype.aether.util.artifact.JavaScopes;

/**
 * Conflict resolution with exclusions in a local repository.
 */
public final class ClasspathExclusionTest {

    /**
     * Temporary repository.
     * @checkstyle VisibilityModifier (3 lines)
     */
    @Rule
    public final transient TemporaryFolder temp = new TemporaryFolder();

    /**
     * An excluded newer transitive version must never replace an allowed one.
     * @throws IOException If the fixture fails
     */
    @Test
    public void ignoresExcludedVersionInEitherRootOrder() throws IOException {
        final File repo = this.repository();
        final Dependency first = ClasspathExclusionTest.root("root-a", true);
        final Dependency second = ClasspathExclusionTest.root("root-b", false);
        for (final List<Dependency> roots : Arrays.asList(
            Arrays.asList(first, second), Arrays.asList(second, first)
        )) {
            MatcherAssert.assertThat(
                "the exclusion must apply before resolving a version conflict",
                ClasspathExclusionTest.names(repo, roots),
                Matchers.containsInAnyOrder("root-a-1.0.jar", "root-b-1.0.jar", "lib-1.0.jar")
            );
        }
    }

    /**
     * Unexcluded versions still compete normally.
     * @throws IOException If the fixture fails
     */
    @Test
    public void keepsLatestUnexcludedVersion() throws IOException {
        final File repo = this.repository();
        final Dependency first = ClasspathExclusionTest.root("root-a", false);
        final Dependency second = ClasspathExclusionTest.root("root-b", false);
        for (final List<Dependency> roots : Arrays.asList(
            Arrays.asList(first, second), Arrays.asList(second, first)
        )) {
            MatcherAssert.assertThat(
                "the newest allowed version must still win",
                ClasspathExclusionTest.names(repo, roots),
                Matchers.containsInAnyOrder("root-a-1.0.jar", "root-b-1.0.jar", "lib-2.0.jar")
            );
        }
    }

    /**
     * A transitive dependency excluded by its only root is still omitted.
     * @throws IOException If the fixture fails
     */
    @Test
    public void omitsSoleExcludedVersion() throws IOException {
        MatcherAssert.assertThat(
            "an excluded artifact must not appear on the classpath",
            ClasspathExclusionTest.names(
                this.repository(),
                Collections.singletonList(ClasspathExclusionTest.root("root-a", true))
            ),
            Matchers.contains("root-a-1.0.jar")
        );
    }

    /**
     * Resolve real artifacts without configuring any remote repositories.
     * @param repo Local repository
     * @param roots Direct dependencies
     * @return Resolved file names
     */
    private static List<String> names(final File repo, final List<Dependency> roots) {
        final MavenProject project = new MavenProject() {
            @Override
            public List<Dependency> getDependencies() {
                return roots;
            }

            @Override
            public List<String> getCompileClasspathElements() {
                return Collections.emptyList();
            }

            @Override
            public List<RemoteRepository> getRemoteProjectRepositories() {
                return Collections.emptyList();
            }
        };
        final List<String> names = new ArrayList<String>();
        for (final File file : new Classpath(project, repo, JavaScopes.COMPILE)) {
            names.add(file.getName());
        }
        return names;
    }

    /**
     * Build a repository with two roots requiring different versions.
     * @return A local repository
     * @throws IOException If creating the fixture fails
     */
    private File repository() throws IOException {
        final File repo = this.temp.newFolder();
        ClasspathExclusionTest.install(repo, "lib", "1.0", "");
        ClasspathExclusionTest.install(repo, "lib", "2.0", "");
        ClasspathExclusionTest.install(repo, "root-a", "1.0", "2.0");
        ClasspathExclusionTest.install(repo, "root-b", "1.0", "1.0");
        return repo;
    }

    /**
     * Install a genuine local Maven artifact and its POM.
     * @param repo Local repository
     * @param name Artifact name
     * @param version Artifact version
     * @param child Version of its transitive dependency, if any
     * @throws IOException If creating the artifact fails
     */
    private static void install(
        final File repo, final String name, final String version, final String child
    ) throws IOException {
        final Path dir = repo.toPath().resolve("fixture").resolve(name).resolve(version);
        Files.createDirectories(dir);
        final String children;
        if (child.isEmpty()) {
            children = "";
        } else {
            children = String.format(
                "<dependencies><dependency><groupId>fixture</groupId>"
                    + "<artifactId>lib</artifactId><version>%s</version>"
                    + "</dependency></dependencies>",
                child
            );
        }
        final String pom = String.format(
            "<project><modelVersion>4.0.0</modelVersion><groupId>fixture</groupId>"
                + "<artifactId>%s</artifactId><version>%s</version>%s</project>",
            name, version, children
        );
        Files.write(
            dir.resolve(name + "-" + version + ".pom"), pom.getBytes(StandardCharsets.UTF_8)
        );
        try (JarOutputStream jar = new JarOutputStream(
            Files.newOutputStream(dir.resolve(name + "-" + version + ".jar"))
        )) {
            jar.putNextEntry(new JarEntry("fixture.txt"));
            jar.write(name.getBytes(StandardCharsets.UTF_8));
            jar.closeEntry();
        }
    }

    /**
     * Build a direct dependency, optionally excluding its transitive lib.
     * @param name Artifact name
     * @param exclude Whether to exclude lib
     * @return The Maven dependency
     */
    private static Dependency root(final String name, final boolean exclude) {
        final Dependency dependency = new Dependency();
        dependency.setGroupId("fixture");
        dependency.setArtifactId(name);
        dependency.setVersion("1.0");
        dependency.setType("jar");
        dependency.setScope(JavaScopes.COMPILE);
        if (exclude) {
            final Exclusion exclusion = new Exclusion();
            exclusion.setGroupId("fixture");
            exclusion.setArtifactId("lib");
            dependency.addExclusion(exclusion);
        }
        return dependency;
    }
}

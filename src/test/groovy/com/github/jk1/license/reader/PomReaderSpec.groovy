/*
 * Copyright 2018 Evgeny Naumenko <jk.vc@mail.ru>
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.github.jk1.license.reader

import com.github.jk1.license.LicenseReportExtension
import com.github.jk1.license.PomData
import com.github.jk1.license.util.CachingPomResolver
import org.gradle.api.artifacts.ModuleVersionIdentifier
import org.gradle.api.artifacts.ResolvedArtifact
import org.gradle.api.artifacts.ResolvedModuleVersion
import org.gradle.testfixtures.ProjectBuilder
import spock.lang.Specification
import spock.lang.TempDir

class PomReaderSpec extends Specification {

    @TempDir
    File tempDir

    LicenseReportExtension config
    PomReader reader

    def setup() {
        config = new LicenseReportExtension(ProjectBuilder.builder().withProjectDir(new File(tempDir, "project")).build())
        CachingPomResolver resolver = new CachingPomResolver(null) {
            @Override
            Collection<org.gradle.api.artifacts.result.ResolvedArtifactResult> resolveArtifacts(String group, String name, String version) {
                return []
            }
        }
        reader = new PomReader(config).withResolver(resolver)
    }

    def "reads a POM from a directory whose name ends with .zip"() {
        given:
        File artifactDir = new File(tempDir, "demo.zip")
        File pom = new File(artifactDir, "META-INF/maven/com.example/demo/pom.xml")
        pom.parentFile.mkdirs()
        pom.text = """\
            <project xmlns="http://maven.apache.org/POM/4.0.0">
              <modelVersion>4.0.0</modelVersion>
              <groupId>com.example</groupId>
              <artifactId>demo</artifactId>
              <version>1.0</version>
              <name>Demo Library</name>
              <licenses>
                <license>
                  <name>Apache-2.0</name>
                  <url>https://www.apache.org/licenses/LICENSE-2.0</url>
                </license>
              </licenses>
            </project>
            """.stripIndent()

        when:
        PomData data = reader.readPomData(artifactWith(artifactDir))

        then:
        data != null
        data.name == "Demo Library"
        data.licenses*.name == ["Apache-2.0"]
    }

    def "returns no POM data for a .zip directory without a POM"() {
        given:
        File artifactDir = new File(tempDir, "empty.zip")
        artifactDir.mkdirs()

        when:
        PomData data = reader.readPomData(artifactWith(artifactDir))

        then:
        data == null
    }

    private ResolvedArtifact artifactWith(File file) {
        ModuleVersionIdentifier id = Stub() {
            getGroup() >> "com.example"
            getName() >> "demo"
            getVersion() >> "1.0"
        }
        ResolvedModuleVersion moduleVersion = Stub() {
            getId() >> id
        }
        ResolvedArtifact artifact = Stub() {
            getFile() >> file
            getModuleVersion() >> moduleVersion
        }
        return artifact
    }
}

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
package com.github.jk1.license

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import spock.lang.Specification
import spock.lang.TempDir

import static com.github.jk1.license.AbstractGradleRunnerFunctionalSpec.fixPathForBuildFile

/**
 * Proves that {@code generateLicenseReport} and {@code checkLicense} store and reuse a configuration-cache
 * entry. TestKit must not use {@code withDebug(true)}: in-process execution cannot store the cache.
 *
 * Gradle 7.x is covered by {@link PluginSpec}; configuration-cache reuse is asserted from Gradle 8,
 * where the feature is stable and {@code --configuration-cache-problems=fail} is the bar we want.
 */
class ConfigurationCacheSpec extends Specification {

    @TempDir
    File testProjectDir

    File settingsFile
    File buildFile
    File reportDir

    def setup() {
        reportDir = new File(testProjectDir, 'build/reports/dependency-license')
        settingsFile = new File(testProjectDir, 'settings.gradle')
        settingsFile << "rootProject.name = 'cc-test'\n"
        buildFile = new File(testProjectDir, 'build.gradle')
    }

    def "generateLicenseReport stores and reuses the configuration cache with gradle #gradle.version"(GradleTestVersion gradle) {
        given:
        buildFile << """
            plugins {
                id 'com.github.jk1.dependency-license-report'
                id 'java'
            }
            repositories {
                mavenCentral()
            }
            dependencies {
                implementation 'org.apache.commons:commons-lang3:3.7'
            }

            import com.github.jk1.license.filter.*
            import com.github.jk1.license.render.*
            licenseReport {
                filters = [new LicenseBundleNormalizer()]
                renderers = [new JsonReportRenderer(), new InventoryHtmlReportRenderer(), new CsvReportRenderer()]
            }
        """
        File report = new File(reportDir, 'index.json')

        when:
        BuildResult result = run(gradle, 'generateLicenseReport')

        then:
        result.task(':generateLicenseReport').outcome == TaskOutcome.SUCCESS
        result.output.contains('Configuration cache entry stored')
        def firstReport = report.text
        firstReport.contains('commons-lang3')

        when:
        reportDir.deleteDir()
        result = run(gradle, 'generateLicenseReport')

        then:
        result.task(':generateLicenseReport').outcome == TaskOutcome.SUCCESS
        result.output.contains('Reusing configuration cache')
        report.text == firstReport

        where:
        gradle << GradleTestVersion.supportedVersionsForCurrentJvmFrom(8)
    }

    def "root project reports on subprojects in parallel and reuses the cache with gradle #gradle.version"(GradleTestVersion gradle) {
        given:
        settingsFile << "include 'sub1', 'sub2'\n"
        buildFile << """
            plugins {
                id 'com.github.jk1.dependency-license-report'
            }

            import com.github.jk1.license.render.*
            licenseReport {
                renderers = [new JsonReportRenderer()]
            }
        """
        subproject('sub1', "implementation 'org.apache.commons:commons-lang3:3.7'")
        subproject('sub2', "implementation 'javax.annotation:javax.annotation-api:1.3.2'")
        File report = new File(reportDir, 'index.json')

        when:
        BuildResult result = run(gradle, '--parallel', 'generateLicenseReport')

        then:
        result.task(':generateLicenseReport').outcome == TaskOutcome.SUCCESS
        report.text.contains('commons-lang3')
        report.text.contains('javax.annotation-api')

        when:
        reportDir.deleteDir()
        result = run(gradle, '--parallel', 'generateLicenseReport')

        then:
        result.output.contains('Reusing configuration cache')
        result.task(':generateLicenseReport').outcome == TaskOutcome.SUCCESS
        report.text.contains('commons-lang3')
        report.text.contains('javax.annotation-api')

        where:
        gradle << GradleTestVersion.supportedVersionsForCurrentJvmFrom(8)
    }

    def "checkLicense stores and reuses the configuration cache with gradle #gradle.version"(GradleTestVersion gradle) {
        given:
        File allowed = new File(testProjectDir, 'allowed-licenses.json')
        allowed << '{ "allowedLicenses": [ { "moduleLicense": "Apache License, Version 2.0" } ] }'
        buildFile << """
            plugins {
                id 'com.github.jk1.dependency-license-report'
                id 'java'
            }
            repositories {
                mavenCentral()
            }
            dependencies {
                implementation 'org.apache.commons:commons-lang3:3.7'
            }

            import com.github.jk1.license.filter.*
            licenseReport {
                filters = [new LicenseBundleNormalizer()]
                allowedLicensesFile = file("${fixPathForBuildFile(allowed.name)}")
            }
        """

        when:
        BuildResult result = run(gradle, 'checkLicense')

        then:
        result.task(':checkLicense').outcome == TaskOutcome.SUCCESS
        result.output.contains('Configuration cache entry stored')

        when:
        result = run(gradle, 'checkLicense')

        then:
        result.output.contains('Reusing configuration cache')
        result.task(':checkLicense').outcome == TaskOutcome.UP_TO_DATE

        where:
        gradle << GradleTestVersion.supportedVersionsForCurrentJvmFrom(8)
    }

    private void subproject(String name, String dependencies) {
        File dir = new File(testProjectDir, name)
        dir.mkdirs()
        new File(dir, 'build.gradle') << """
            plugins {
                id 'java-library'
            }
            repositories {
                mavenCentral()
            }
            dependencies {
                $dependencies
            }
        """
    }

    private GradleRunner runner(GradleTestVersion gradle, String... arguments) {
        GradleRunner.create()
            .withGradleVersion(gradle.version)
            .withProjectDir(testProjectDir)
            .withArguments([
                '--configuration-cache',
                '--configuration-cache-problems=fail',
                '--stacktrace'
            ] + arguments.toList())
            .withPluginClasspath()
            .forwardOutput()
    }

    private BuildResult run(GradleTestVersion gradle, String... arguments) {
        runner(gradle, arguments).build()
    }
}

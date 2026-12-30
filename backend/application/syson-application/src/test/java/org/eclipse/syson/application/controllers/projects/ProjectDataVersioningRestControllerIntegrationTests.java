/*******************************************************************************
 * Copyright (c) 2024, 2026 Obeo.
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Obeo - initial API and implementation
 *******************************************************************************/
package org.eclipse.syson.application.controllers.projects;

import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import org.apache.commons.io.FileUtils;
import org.eclipse.sirius.web.tests.services.api.IGivenInitialServerState;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.data.SimpleProjectElementsTestProjectData;
import org.eclipse.syson.tests.api.GivenSysONServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.transaction.annotation.Transactional;

/**
 * Integration tests of the project data versioning REST controller.
 *
 * @author arichard
 */
@Transactional
@SuppressWarnings("checkstyle:MultipleStringLiterals")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class ProjectDataVersioningRestControllerIntegrationTests extends AbstractIntegrationTests {

    private static final String INVALID_PROJECT = "55555555-5555-5555-5555-555555555555";

    private static final String PACKAGE_1_ELEMENT_ID = "d51791b8-6666-46e3-8c60-c975e1f3e490";

    @Autowired
    private IGivenInitialServerState givenInitialServerState;

    @LocalServerPort
    private String port;

    private String getHTTPBaseUrl() {
        return "http://localhost:" + this.port;
    }

    @BeforeEach
    public void beforeEach() {
        this.givenInitialServerState.initialize();
    }

    @DisplayName("GIVEN the SysON REST API, WHEN we ask for all changes, THEN all changes should be returned")
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @Test
    public void givenSysONRestAPIWhenWeAskForAllChangesThenAllChangesShouldBeReturned() {
        var webTestClient = WebTestClient.bindToServer()
                .baseUrl(this.getHTTPBaseUrl())
                .responseTimeout(Duration.ofSeconds(30))
                .build();

        String expectedJSON = null;
        try {
            var classPathResource = new ClassPathResource("simple_project_changes.json");
            expectedJSON = FileUtils.readFileToString(classPathResource.getFile(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            fail(e);
        }

        var uri = String.format("/api/rest/projects/%s/commits/%s/changes", SimpleProjectElementsTestProjectData.PROJECT_ID, SimpleProjectElementsTestProjectData.PROJECT_ID);
        webTestClient.get()
                .uri(uri)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .json(expectedJSON);
    }

    @DisplayName("GIVEN the SysON REST API, WHEN we ask for all changes in an unknown project, THEN it should return an error")
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @Test
    public void givenSysONRestAPIWhenWeAskForAllChangesInUnknownProjectThenItShouldReturnAnError() {
        var webTestClient = WebTestClient.bindToServer()
                .baseUrl(this.getHTTPBaseUrl())
                .responseTimeout(Duration.ofSeconds(30))
                .build();

        var uri = String.format("/api/rest/projects/%s/commits/%s/changes", INVALID_PROJECT, INVALID_PROJECT);
        webTestClient.get()
                .uri(uri)
                .exchange()
                .expectStatus()
                .isNotFound();
    }

    @DisplayName("GIVEN the SysON REST API, WHEN we ask for changes of a specific element, THEN those changes should be returned")
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @Test
    public void givenSysONRestAPIWhenWeAskForChangesOfASpecificElementThenThoseChangesShouldBeReturned() {
        var webTestClient = WebTestClient.bindToServer()
                .baseUrl(this.getHTTPBaseUrl())
                .responseTimeout(Duration.ofSeconds(30))
                .build();

        String expectedJSON = null;
        try {
            var classPathResource = new ClassPathResource("part_changes.json");
            expectedJSON = FileUtils.readFileToString(classPathResource.getFile(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            fail(e);
        }

        var computedChangeId = UUID.nameUUIDFromBytes((SimpleProjectElementsTestProjectData.PROJECT_ID + SimpleProjectElementsTestProjectData.SemanticIds.PART_ID).getBytes()).toString();
        var uri = String.format("/api/rest/projects/%s/commits/%s/changes/%s", SimpleProjectElementsTestProjectData.PROJECT_ID, SimpleProjectElementsTestProjectData.PROJECT_ID, computedChangeId);
        webTestClient.get()
                .uri(uri)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .json(expectedJSON);
    }

    @DisplayName("GIVEN the SysON REST API, WHEN we ask for specific changes in an unknown project, THEN it should return an error")
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @Test
    public void givenSysONRestAPIWhenWeAskForSpecificChangesInUnknownProjectThenItShouldReturnAnError() {
        var webTestClient = WebTestClient.bindToServer()
                .baseUrl(this.getHTTPBaseUrl())
                .responseTimeout(Duration.ofSeconds(30))
                .build();

        var computedChangeId = UUID.nameUUIDFromBytes((INVALID_PROJECT + SimpleProjectElementsTestProjectData.SemanticIds.PART_ID).getBytes()).toString();
        var uri = String.format("/api/rest/projects/%s/commits/%s/changes/%s", INVALID_PROJECT, INVALID_PROJECT, computedChangeId);
        webTestClient.get()
                .uri(uri)
                .exchange()
                .expectStatus()
                .isNotFound();
    }

    @DisplayName("GIVEN the SysON REST API, WHEN we create an element without owner with a new identity, THEN it should be added to the root elements with this identity")
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @Test
    public void givenSysONRestAPIWhenWeCreateAnElementWithANewIdentityThenItShouldBeARootElement() {
        var packageId = "8c1f4b2a-3d5e-4f60-9a7b-1c2d3e4f5a60";
        this.createCommit("""
                {
                  "@type": "CommitRequest",
                  "change": [
                    {
                      "@type": "DataVersionRequest",
                      "identity": { "@id": "%1$s", "@type": "DataIdentity" },
                      "payload": { "@type": "Package", "@id": "%1$s", "elementId": "%1$s", "declaredName": "NewPackage" }
                    }
                  ]
                }
                """.formatted(packageId));

        this.get("/elements/" + packageId)
                .jsonPath("$['@id']").isEqualTo(packageId)
                .jsonPath("$['@type']").isEqualTo("Package")
                .jsonPath("$.declaredName").isEqualTo("NewPackage");
        this.get("/roots")
                .jsonPath("$[?(@.declaredName == 'NewPackage')]['@id']").isEqualTo(packageId)
                .jsonPath("$[?(@.declaredName == 'Package1')]").exists();
    }

    @DisplayName("GIVEN the SysON REST API, WHEN we create an owned element with new identities, THEN it should be added to its owner")
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @Test
    public void givenSysONRestAPIWhenWeCreateAnOwnedElementWithNewIdentitiesThenItShouldBeAddedToItsOwner() {
        var membershipId = "8c1f4b2a-3d5e-4f60-9a7b-1c2d3e4f5a61";
        var partDefinitionId = "8c1f4b2a-3d5e-4f60-9a7b-1c2d3e4f5a62";
        this.createCommit("""
                {
                  "@type": "CommitRequest",
                  "change": [
                    {
                      "@type": "DataVersionRequest",
                      "identity": { "@id": "%1$s", "@type": "DataIdentity" },
                      "payload": { "@type": "PartDefinition", "declaredName": "Vehicle" }
                    },
                    {
                      "@type": "DataVersionRequest",
                      "identity": { "@id": "%2$s", "@type": "DataIdentity" },
                      "payload": { "@type": "OwningMembership", "ownedRelatedElement": [{ "@id": "%1$s" }] }
                    },
                    {
                      "@type": "DataVersionRequest",
                      "identity": { "@id": "%3$s", "@type": "DataIdentity" },
                      "payload": { "@type": "Package", "ownedRelationship": [{ "@id": "%2$s" }] }
                    }
                  ]
                }
                """.formatted(partDefinitionId, membershipId, PACKAGE_1_ELEMENT_ID));

        this.get("/elements/" + partDefinitionId)
                .jsonPath("$.declaredName").isEqualTo("Vehicle")
                .jsonPath("$.owner['@id']").isEqualTo(PACKAGE_1_ELEMENT_ID)
                .jsonPath("$.owningMembership['@id']").isEqualTo(membershipId);
    }

    @DisplayName("GIVEN the SysON REST API, WHEN we send a change with the identity of an existing element, THEN this element should be updated")
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @Test
    public void givenSysONRestAPIWhenWeSendAChangeWithAnExistingIdentityThenTheElementShouldBeUpdated() {
        this.createCommit("""
                {
                  "@type": "CommitRequest",
                  "change": [
                    {
                      "@type": "DataVersionRequest",
                      "identity": { "@id": "%1$s", "@type": "DataIdentity" },
                      "payload": { "@type": "Package", "declaredName": "RenamedPackage" }
                    }
                  ]
                }
                """.formatted(PACKAGE_1_ELEMENT_ID));

        this.get("/roots")
                .jsonPath("$.length()").isEqualTo(2)
                .jsonPath("$[0]['@id']").isEqualTo(PACKAGE_1_ELEMENT_ID)
                .jsonPath("$[0].declaredName").isEqualTo("RenamedPackage")
                .jsonPath("$[1].declaredName").isEqualTo("Package2");
    }

    private void createCommit(String body) {
        this.getWebTestClient().post()
                .uri(String.format("/api/rest/projects/%s/commits", SimpleProjectElementsTestProjectData.PROJECT_ID))
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchange()
                .expectStatus()
                .isCreated();
    }

    private WebTestClient.BodyContentSpec get(String path) {
        return this.getWebTestClient().get()
                .uri(String.format("/api/rest/projects/%s/commits/%s", SimpleProjectElementsTestProjectData.PROJECT_ID, SimpleProjectElementsTestProjectData.PROJECT_ID) + path)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody();
    }

    private WebTestClient getWebTestClient() {
        return WebTestClient.bindToServer()
                .baseUrl(this.getHTTPBaseUrl())
                .responseTimeout(Duration.ofSeconds(30))
                .build();
    }
}

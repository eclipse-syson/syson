/*******************************************************************************
 * Copyright (c) 2025, 2026 Obeo.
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
package org.eclipse.syson.application.libraries.update;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IEditingContextSearchService;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.web.application.editingcontext.services.api.IEditingContextSnapshot;
import org.eclipse.sirius.web.application.editingcontext.services.api.IEditingContextSnapshotService;
import org.eclipse.sirius.web.tests.services.api.IGivenInitialServerState;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.data.SimpleProjectElementsTestProjectData;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.metamodel.util.ElementUtil;
import org.eclipse.syson.sysml.util.LibraryNamespaceProvider;
import org.eclipse.syson.sysml.util.NonResolvingReads;
import org.eclipse.syson.util.SysONEContentAdapter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlConfig;
import org.springframework.transaction.annotation.Transactional;

/**
 * Integration tests of the editing context snapshot service.
 *
 * @author gdaniel
 */
@Transactional
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class SysONEditingContextSnapshotServiceTests extends AbstractIntegrationTests {

    @Autowired
    private IGivenInitialServerState givenInitialServerState;

    @Autowired
    private IEditingContextSnapshotService editingContextSnapshotService;

    @Autowired
    private IEditingContextSearchService editingContextSearchService;

    @BeforeEach
    public void beforeEach() {
        this.givenInitialServerState.initialize();
    }

    /**
     * Restores snapshots of the same SysON project twice and checks that the resource counts are preserved, each SysON
     * adapter type has one instance, and namespaces resolve to the current standard libraries.
     */
    @Test
    @DisplayName("GIVEN a SysON editing context with standard libraries, WHEN snapshots are restored twice, THEN adapters stay unique and namespaces resolve to the restored libraries")
    @Sql(scripts = { SimpleProjectElementsTestProjectData.SCRIPT_PATH }, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD,
            config = @SqlConfig(transactionMode = SqlConfig.TransactionMode.ISOLATED))
    @Sql(scripts = { "/scripts/cleanup.sql" }, executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD, config = @SqlConfig(transactionMode = SqlConfig.TransactionMode.ISOLATED))
    public void restoresSnapshotsTwiceWithoutAccumulatingAdapters() {
        // GIVEN a project with its documents, standard libraries and SysON adapters loaded
        Optional<IEditingContext> optionalEditingContext = this.editingContextSearchService.findById(SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID);
        assertThat(optionalEditingContext).isPresent()
                .get()
                .isInstanceOf(IEMFEditingContext.class);
        IEMFEditingContext siriusWebEditingContext = (IEMFEditingContext) optionalEditingContext.get();
        ResourceSet resourceSet = siriusWebEditingContext.getDomain().getResourceSet();
        List<Resource> resources = resourceSet.getResources();
        int initialNumberOfResources = resources.size();
        long initialNumberOfStandardLibraryResources = resources.stream().filter(ElementUtil::isStandardLibraryResource).count();

        // WHEN the first snapshot is created and restored
        IEditingContextSnapshot firstSnapshot = this.editingContextSnapshotService.createSnapshot(siriusWebEditingContext).orElseThrow();
        this.editingContextSnapshotService.restoreSnapshot(siriusWebEditingContext, firstSnapshot);

        // THEN exactly one adapter of each SysON type is registered and namespace resolution uses the restored libraries
        assertRestoredAdapters(resourceSet);

        // WHEN a new snapshot of that same context is created and restored
        IEditingContextSnapshot secondSnapshot = this.editingContextSnapshotService.createSnapshot(siriusWebEditingContext).orElseThrow();
        this.editingContextSnapshotService.restoreSnapshot(siriusWebEditingContext, secondSnapshot);

        // THEN adapters are still unique, namespaces resolve to the latest libraries, and resource counts are preserved
        assertRestoredAdapters(resourceSet);
        assertThat(resources.size()).isEqualTo(initialNumberOfResources);
        long updatedNumberOfStandardLibraryResources = resources.stream().filter(ElementUtil::isStandardLibraryResource).count();
        assertThat(updatedNumberOfStandardLibraryResources).isEqualTo(initialNumberOfStandardLibraryResources);
    }

    private static void assertRestoredAdapters(ResourceSet resourceSet) {
        assertThat(resourceSet.eAdapters()).filteredOn(SysONEContentAdapter.class::isInstance).hasSize(1);
        assertThat(resourceSet.eAdapters()).filteredOn(LibraryNamespaceProvider.class::isInstance).hasSize(1);

        LibraryNamespaceProvider provider = LibraryNamespaceProvider.get(resourceSet);
        Namespace stringType = NonResolvingReads.compute(() -> provider.getNamespaceFromLibrary("ScalarValues::String"));
        assertThat(stringType).isNotNull();
        Resource libraryResource = stringType.eResource();
        assertThat(libraryResource).isNotNull();
        assertThat(libraryResource.getResourceSet()).isSameAs(resourceSet);
        assertThat(ElementUtil.isStandardLibraryResource(libraryResource)).isTrue();
    }

}

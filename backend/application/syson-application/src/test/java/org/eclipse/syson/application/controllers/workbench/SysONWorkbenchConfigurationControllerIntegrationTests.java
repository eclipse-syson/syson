/*******************************************************************************
 * Copyright (c) 2026 Obeo.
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
package org.eclipse.syson.application.controllers.workbench;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;

import java.util.List;
import java.util.Map;

import org.eclipse.sirius.web.tests.graphql.EditingContextWorkbenchConfigurationQueryRunner;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.data.InterconnectionViewEmptyTestProjectData;
import org.eclipse.syson.tests.api.GivenSysONServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * Integration tests of the workbench configuration.
 *
 * @author mbats
 */
@Transactional
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class SysONWorkbenchConfigurationControllerIntegrationTests extends AbstractIntegrationTests {

    private static final String PANELS_PATH = "$.data.viewer.editingContext.workbenchConfiguration.workbenchPanels";

    @Autowired
    private EditingContextWorkbenchConfigurationQueryRunner editingContextWorkbenchConfigurationQueryRunner;

    @DisplayName("GIVEN a SysML project, WHEN the workbench configuration is requested, THEN the Explorer, Views and Details views are active")
    @GivenSysONServer({ InterconnectionViewEmptyTestProjectData.SCRIPT_PATH })
    @Test
    public void givenSysMLProjectWhenWorkbenchConfigurationIsRequestedThenViewsPanelIsActive() {
        var result = this.editingContextWorkbenchConfigurationQueryRunner.run(Map.of("editingContextId", InterconnectionViewEmptyTestProjectData.EDITING_CONTEXT_ID));

        List<Boolean> openPanels = JsonPath.read(result.data(), PANELS_PATH + "[*].isOpen");
        assertThat(openPanels).containsExactly(true, true);

        List<String> leftViews = JsonPath.read(result.data(), PANELS_PATH + "[?(@.id=='left')].views[*].id");
        assertThat(leftViews).containsExactly("explorer", "views-explorer", "validation", "search");

        List<String> rightViews = JsonPath.read(result.data(), PANELS_PATH + "[?(@.id=='right')].views[*].id");
        assertThat(rightViews).containsExactly("details", "query", "related-views", "related-elements");

        List<String> activeViews = JsonPath.read(result.data(), PANELS_PATH + "[*].views[?(@.isActive==true)].id");
        assertThat(activeViews).containsExactly("explorer", "views-explorer", "details");

        List<Integer> viewsExplorerDefaultExpandedDepth = JsonPath.read(result.data(), PANELS_PATH + "[*].views[?(@.id=='views-explorer')].defaultExpandedDepth");
        assertThat(viewsExplorerDefaultExpandedDepth).containsExactly(2);
    }
}

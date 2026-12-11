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
package org.eclipse.syson.tree.explorer.view.services;

import java.util.List;
import java.util.Objects;

import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.variables.CoreVariables;
import org.eclipse.sirius.components.representations.IRepresentationDescription;
import org.eclipse.sirius.components.representations.IRepresentationRenderVariableCustomizer;
import org.eclipse.sirius.components.representations.VariableManager;
import org.eclipse.sirius.web.application.UUIDParser;
import org.eclipse.sirius.web.application.views.explorer.services.ExplorerDescriptionProvider;
import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.RepresentationMetadata;
import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.services.api.IRepresentationMetadataSearchService;
import org.eclipse.syson.tree.explorer.services.ExplorerRepresentationMetadata;
import org.eclipse.syson.tree.explorer.view.SysONExplorerTreeDescriptionProvider;
import org.eclipse.syson.util.SysONRepresentationDescriptionIdentifiers;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.stereotype.Service;

/**
 * Provides additional render variables to be used by {@link SysONExplorerTreeDescriptionProvider} to reduce the amount of duplicate work (notably database access):
 *
 * <dl>
 * <dt>{@code existingRepresentations}<dt>
 * <dd>the list of all {@RepresentationMetadata representations} present in the current editing context.</dd>
 * </dl>
 *
 * @author arichard
 */
@Service
public class SysONExplorerRenderVariablesCustomizer implements IRepresentationRenderVariableCustomizer {

    private final IRepresentationMetadataSearchService representationMetadataSearchService;

    private final boolean textualEditorEnabled;

    /**
     * Configures metadata visibility for the Explorer.
     */
    public SysONExplorerRenderVariablesCustomizer(IRepresentationMetadataSearchService representationMetadataSearchService,
            @Value("${org.eclipse.syson.textual.representation.enabled:true}") boolean textualEditorEnabled) {
        this.representationMetadataSearchService = Objects.requireNonNull(representationMetadataSearchService);
        this.textualEditorEnabled = textualEditorEnabled;
    }

    /**
     * Provides the same indexed, filtered snapshot used by explicit tree traversal.
     */
    @Override
    public VariableManager customize(IRepresentationDescription representationDescription, VariableManager variableManager) {
        if (SysONExplorerTreeDescriptionProvider.SYSON_EXPLORER.equals(representationDescription.getLabel())) {
            var optionalEditingContext = variableManager.get(CoreVariables.EDITING_CONTEXT.name(), IEditingContext.class);
            if (optionalEditingContext.isPresent()) {
                VariableManager customizedVariableManager = variableManager.createChild();
                customizedVariableManager.put(ExplorerDescriptionProvider.EXISTING_REPRESENTATIONS, this.getRepresentations(optionalEditingContext.get()));
                return customizedVariableManager;
            }
        }
        return variableManager;
    }

    /** Indexes the fetched metadata directly and filters saved textual views when the editor is disabled. */
    public List<RepresentationMetadata> getRepresentations(IEditingContext editingContext) {
        var metadata = new UUIDParser().parse(editingContext.getId())
                .map(id -> this.representationMetadataSearchService.findAllRepresentationMetadataBySemanticData(AggregateReference.to(id)))
                .orElse(List.of());
        if (!this.textualEditorEnabled) {
            metadata = metadata.stream()
                    .filter(representation -> !SysONRepresentationDescriptionIdentifiers.TEXTUAL_VIEW_DESCRIPTION_ID.equals(representation.getDescriptionId()))
                    .toList();
        }
        return new ExplorerRepresentationMetadata(metadata);
    }
}

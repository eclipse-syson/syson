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
package org.eclipse.syson.application.views.explorer;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IURLParser;
import org.eclipse.sirius.components.diagrams.description.DiagramDescription;
import org.eclipse.sirius.components.representations.IRepresentationDescription;
import org.eclipse.sirius.web.application.views.viewsexplorer.services.RepresentationDescriptionType;
import org.eclipse.sirius.web.application.views.viewsexplorer.services.RepresentationKind;
import org.eclipse.sirius.web.application.views.viewsexplorer.services.api.IViewsExplorerContentServiceDelegate;
import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.RepresentationMetadata;
import org.eclipse.syson.sysml.ViewDefinition;
import org.eclipse.syson.sysml.ViewUsage;
import org.springframework.stereotype.Service;

/**
 * Customize the retrieval of the content of the views explorer for SysON.
 *
 * @author frouene
 */
@Service
public class SysONViewsExplorerContentServiceDelegate implements IViewsExplorerContentServiceDelegate {

    private final IURLParser urlParser;

    private final IObjectSearchService objectSearchService;

    public SysONViewsExplorerContentServiceDelegate(IURLParser urlParser, IObjectSearchService objectSearchService) {
        this.urlParser = Objects.requireNonNull(urlParser);
        this.objectSearchService = Objects.requireNonNull(objectSearchService);
    }

    @Override
    public boolean canHandle(IEditingContext editingContext) {
        return true;
    }

    @Override
    public List<RepresentationKind> getContents(IEditingContext editingContext, List<RepresentationMetadata> representationMetadata, Map<String, IRepresentationDescription> representationDescriptions) {
        var descriptionTypes = this.groupByDescriptionType(editingContext, representationMetadata, representationDescriptions);
        return this.groupByKind(descriptionTypes);
    }

    private List<RepresentationDescriptionType> groupByDescriptionType(IEditingContext editingContext, List<RepresentationMetadata> allMetadata,
            Map<String, IRepresentationDescription> allDescriptions) {
        var groups = allMetadata.stream()
                .collect(Collectors.groupingBy(metadata -> this.getDescriptionGroup(editingContext, metadata)));
        return groups.entrySet().stream()
                .map(entry -> {
                    var group = entry.getKey();
                    return Optional.ofNullable(allDescriptions.get(group.descriptionId()))
                            .map(description -> {
                                String id = group.descriptionId();
                                if (description instanceof DiagramDescription && group.viewDefinition() != null) {
                                    id = Objects.requireNonNullElse(group.viewDefinition().getDeclaredShortName(), id);
                                }
                                return new RepresentationDescriptionType(id, description, entry.getValue());
                            });
                })
                .flatMap(Optional::stream)
                .toList();
    }

    private DescriptionGroup getDescriptionGroup(IEditingContext editingContext, RepresentationMetadata metadata) {
        var viewDefinition = this.objectSearchService.getObject(editingContext, metadata.getTargetObjectId())
                .filter(ViewUsage.class::isInstance)
                .map(ViewUsage.class::cast)
                .map(ViewUsage::getViewDefinition)
                .orElse(null);
        return new DescriptionGroup(metadata.getDescriptionId(), viewDefinition);
    }

    /** The description shared by the representations and, for view usages, their SysML view definition. */
    private record DescriptionGroup(String descriptionId, ViewDefinition viewDefinition) {
    }

    private List<RepresentationKind> groupByKind(List<RepresentationDescriptionType> descriptionTypes) {
        return descriptionTypes.stream()
                .collect(Collectors.groupingBy(descType -> descType.representationsMetadata().get(0).getKind()))
                .entrySet().stream()
                .map(entry -> {
                    var kindId = entry.getKey();
                    var kindName = this.urlParser.getParameterValues(kindId).get("type").get(0);
                    return new RepresentationKind(kindId, kindName, entry.getValue());
                })
                .toList();
    }
}

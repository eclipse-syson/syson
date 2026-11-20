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
package org.eclipse.syson.table.configurations.view;

import org.eclipse.sirius.components.view.RepresentationDescription;
import org.eclipse.sirius.components.view.builder.generated.form.FormBuilders;
import org.eclipse.sirius.components.view.builder.providers.IColorProvider;
import org.eclipse.sirius.components.view.builder.providers.IRepresentationDescriptionProvider;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.util.AQLConstants;
import org.eclipse.syson.util.SysMLMetamodelHelper;

/**
 * Example form embedding the reusable configuration table widget.
 *
 * @author Jerome Gout
 */
public class CTVFormDescriptionProvider implements IRepresentationDescriptionProvider {

    public static final String DESCRIPTION_NAME = "Configurations Form";

    /**
     * Creates a form that configures the selected SysML usage or definition through a table widget.
     *
     * @param colorProvider
     *            the available view colors
     * @return the example form description
     */
    @Override
    public RepresentationDescription create(IColorProvider colorProvider) {
        FormBuilders formBuilders = new FormBuilders();
        String domainType = SysMLMetamodelHelper.buildQualifiedName(SysmlPackage.eINSTANCE.getType());
        return formBuilders.newFormDescription()
                .name(DESCRIPTION_NAME)
                .titleExpression("aql:'Configurations'")
                .domainType(domainType)
                .pages(formBuilders.newPageDescription()
                        .name("Configurations")
                        .labelExpression("Configurations")
                        .domainType(domainType)
                        .semanticCandidatesExpression(AQLConstants.AQL_SELF)
                        .groups(formBuilders.newGroupDescription()
                                .name("Configuration values")
                                .labelExpression("Configuration values")
                                .semanticCandidatesExpression(AQLConstants.AQL_SELF)
                                .children(new CTVTableDescriptionProvider().createTableWidget())
                                .build())
                        .build())
                .build();
    }
}

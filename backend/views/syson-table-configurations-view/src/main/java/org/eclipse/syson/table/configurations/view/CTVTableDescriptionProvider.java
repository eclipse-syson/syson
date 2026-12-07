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

import java.util.List;

import org.eclipse.sirius.components.view.RepresentationDescription;
import org.eclipse.sirius.components.view.builder.generated.table.TableBuilders;
import org.eclipse.sirius.components.view.builder.generated.tablewidget.TableWidgetBuilders;
import org.eclipse.sirius.components.view.builder.generated.view.ViewBuilders;
import org.eclipse.sirius.components.view.builder.providers.IColorProvider;
import org.eclipse.sirius.components.view.builder.providers.IRepresentationDescriptionProvider;
import org.eclipse.sirius.components.view.table.CellDescription;
import org.eclipse.sirius.components.view.table.ColumnDescription;
import org.eclipse.sirius.components.view.table.RowDescription;
import org.eclipse.sirius.components.view.widget.tablewidget.TableWidgetDescription;
import org.eclipse.syson.services.ContextualFeatureChainObjectService;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.table.configurations.view.services.CTVMutationServices;
import org.eclipse.syson.table.configurations.view.services.CTVQueryServices;
import org.eclipse.syson.util.AQLConstants;
import org.eclipse.syson.util.ServiceMethod;
import org.eclipse.syson.util.SysMLMetamodelHelper;

/**
 * Description of the Configurations Table View using the ViewBuilder API from Sirius Web.
 *
 * @author Jerome Gout
 */
public class CTVTableDescriptionProvider implements IRepresentationDescriptionProvider {

    public static final String DESCRIPTION_NAME = "Configurations Table View";

    public static final String NEW_VALUE_CELL_DESCRIPTION_NAME = "CTV-CellDescription-NewValue";

    private final TableBuilders tableBuilders = new TableBuilders();

    /**
     * Creates the configurations table description with feature-chain rows and editable value columns.
     *
     * @param colorProvider
     *            the available view colors
     * @return the configurations table description
     */
    @Override
    public RepresentationDescription create(IColorProvider colorProvider) {
        return this.tableBuilders.newTableDescription()
                .name(DESCRIPTION_NAME)
                .titleExpression("aql:'view'+ Sequence{self.existingViewUsagesCountForRepresentationCreation(), 1}->sum()")
                .domainType(SysMLMetamodelHelper.buildQualifiedName(SysmlPackage.eINSTANCE.getType()))
                .columnDescriptions(this.createColumns().toArray(ColumnDescription[]::new))
                .cellDescriptions(this.createCells().toArray(CellDescription[]::new))
                .rowDescription(this.createRowDescription(ServiceMethod.of4(CTVQueryServices::getPaginatedConfigurableFeatureChains)
                        .aqlSelf("globalFilterData", "cursor", "direction", "size")))
                .pageSizeOptionsExpression("aql:Sequence{10,20,50}")
                .defaultPageSizeIndexExpression("1")
                .useStripedRowsExpression(AQLConstants.AQL_TRUE)
                .enableSubRows(false)
                .build();
    }

    /**
     * Creates a configuration table widget sharing the standalone table's columns and cells. Its rows use the
     * unpaginated configuration query because forms do not provide standalone table pagination variables.
     *
     * @return a new widget description that can be contained in a form group
     */
    public TableWidgetDescription createTableWidget() {
        return new TableWidgetBuilders().newTableWidgetDescription()
                .name("CTV-TableWidget-Configurations")
                .labelExpression("Configurations")
                .columnDescriptions(this.createColumns().toArray(ColumnDescription[]::new))
                .cellDescriptions(this.createCells().toArray(CellDescription[]::new))
                .rowDescription(this.createRowDescription(ServiceMethod.of0(CTVQueryServices::getConfigurableFeatureChains).aqlSelf()
                        + "->toPaginatedData()"))
                .useStripedRowsExpression(AQLConstants.AQL_TRUE)
                .build();
    }

    private List<ColumnDescription> createColumns() {
        ColumnDescription newValueColumnDescription = this.tableBuilders.newColumnDescription()
                .name("CTV-ColumnDescription-NewValue")
                .semanticCandidatesExpression("aql:'value'")
                .headerLabelExpression("Value")
                .initialWidthExpression("250")
                .isResizableExpression(AQLConstants.AQL_TRUE)
                .isSortableExpression(AQLConstants.AQL_FALSE)
                .build();

        ColumnDescription inheritedValueColumnDescription = this.tableBuilders.newColumnDescription()
                .name("CTV-ColumnDescription-InheritedValue")
                .semanticCandidatesExpression("aql:'inherited'")
                .headerLabelExpression("Inherited Value")
                .initialWidthExpression("250")
                .isResizableExpression(AQLConstants.AQL_TRUE)
                .isSortableExpression(AQLConstants.AQL_FALSE)
                .build();

        return List.of(newValueColumnDescription, inheritedValueColumnDescription);
    }

    private List<CellDescription> createCells() {
        CellDescription newValueCellDescription = this.tableBuilders.newCellDescription()
                .name(NEW_VALUE_CELL_DESCRIPTION_NAME)
                .preconditionExpression("aql:columnTargetObject == 'value' and self.isExpressionEditableFeatureChain()")
                .build();

        CellDescription enumerationValueCellDescription = this.tableBuilders.newCellDescription()
                .name("CTV-CellDescription-EnumerationValue")
                .preconditionExpression("aql:columnTargetObject == 'value' and self.isEnumerationSelectableFeatureChain()")
                .valueExpression(ServiceMethod.of0(CTVQueryServices::getLocalEnumerationValue).aqlSelf())
                .cellWidgetDescription(this.tableBuilders.newCellSelectWidgetDescription()
                        .candidatesExpression(ServiceMethod.of0(CTVQueryServices::getEnumerationCandidates).aqlSelf())
                        .candidateLabelExpression(ServiceMethod.of0(CTVQueryServices::getEnumerationValueLabel).aql("candidate"))
                        .body(new ViewBuilders().newChangeContext()
                                .expression(ServiceMethod.of1(CTVMutationServices::setEnumerationValue).aqlSelf("newValue"))
                                .build())
                        .build())
                .build();

        CellDescription variationValueCellDescription = this.tableBuilders.newCellDescription()
                .name("CTV-CellDescription-VariationValue")
                .preconditionExpression("aql:columnTargetObject == 'value' and self.isVariationFeatureChain()")
                .valueExpression(ServiceMethod.of0(CTVQueryServices::getLocalVariationValue).aqlSelf())
                .cellWidgetDescription(this.tableBuilders.newCellSelectWidgetDescription()
                        .candidatesExpression(ServiceMethod.of0(CTVQueryServices::getVariationCandidates).aqlSelf())
                        .candidateLabelExpression("aql:candidate.name")
                        .body(new ViewBuilders().newChangeContext()
                                .expression(ServiceMethod.of1(CTVMutationServices::setVariationValue).aqlSelf("newValue"))
                                .build())
                        .build())
                .build();

        CellDescription inheritedValueCellDescription = this.tableBuilders.newCellDescription()
                .name("CTV-CellDescription-InheritedValue")
                .preconditionExpression("aql:columnTargetObject == 'inherited'")
                .valueExpression(ServiceMethod.of0(CTVQueryServices::getInheritedFeatureChainValue).aqlSelf())
                .cellWidgetDescription(this.tableBuilders.newCellLabelWidgetDescription().build())
                .build();

        return List.of(newValueCellDescription, enumerationValueCellDescription, variationValueCellDescription, inheritedValueCellDescription);
    }

    /**
     * Creates the shared row presentation using the candidates expression appropriate to its hosting representation.
     *
     * @param semanticCandidatesExpression
     *            the expression returning configuration rows as paginated data
     * @return a new configuration row description
     */
    private RowDescription createRowDescription(String semanticCandidatesExpression) {
        return this.tableBuilders.newRowDescription()
                .name("CTV-RowDescription-Feature")
                .semanticCandidatesExpression(semanticCandidatesExpression)
                .depthLevelExpression("0")
                .hasChildrenExpression(AQLConstants.AQL_FALSE)
                .headerIconExpression(ServiceMethod.of0(ContextualFeatureChainObjectService::getImagePaths).aqlSelf())
                .headerLabelExpression(ServiceMethod.of0(CTVQueryServices::getFeatureChainLabel).aqlSelf())
                .initialHeightExpression("-1")
                .isResizableExpression(AQLConstants.AQL_FALSE)
                .build();
    }
}

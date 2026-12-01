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
package org.eclipse.syson.sysml.validation.rules;

import java.util.Optional;
import java.util.function.Function;

import org.eclipse.emf.common.util.Diagnostic;
import org.eclipse.syson.sysml.CrossSubsetting;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.ReferenceSubsetting;
import org.eclipse.syson.sysml.Subsetting;
import org.eclipse.syson.sysml.SysmlPackage;

/**
 * Provides contextual accessibility diagnostics for subsetting relationships.
 *
 * @author Arthur Daussy
 */
public class ValidateSubsettingFeaturingTypesRule extends AbstractDynamicValidationRule {

    /**
     * Creates the subsetting accessibility rule with warning severity.
     */
    public ValidateSubsettingFeaturingTypesRule() {
        super(SysmlPackage.eINSTANCE.getSubsetting(), "validateSubsettingFeaturingTypes",
                "aql:self.subsettingFeature.canAccess(self.subsettedFeature)", Diagnostic.WARNING);
    }
    @Override
    public Optional<String> getMessage(String location, Element element, Function<Element, String> elementLabel) {
        if (element instanceof Subsetting subsetting) {
            Feature source = subsetting.getSubsettingFeature();
            Feature target = subsetting.getSubsettedFeature();
            if (source != null && !source.eIsProxy() && target != null && !target.eIsProxy()) {
                String verb = switch (subsetting) {
                    case Redefinition ignored -> "redefine";
                    case CrossSubsetting ignored -> "cross";
                    case ReferenceSubsetting ignored -> "reference";
                    default -> "subset";
                };
                String text = "'%s' cannot %s '%s' because the target feature is inaccessible from the source feature's context. [%s]"
                        .formatted(elementLabel.apply(source), verb, elementLabel.apply(target), location);
                return Optional.of(text);
            }
        }
        return Optional.empty();
    }
}

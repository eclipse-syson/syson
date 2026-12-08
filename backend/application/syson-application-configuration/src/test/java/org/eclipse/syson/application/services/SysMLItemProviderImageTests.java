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
package org.eclipse.syson.application.services;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.emf.edit.provider.IItemLabelProvider;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.provider.SysmlItemProviderAdapterFactory;
import org.junit.jupiter.api.Test;

/**
 * Checks the icons the SysML item providers supply to graphical tools and trees.
 *
 * @author cbrun
 */
public class SysMLItemProviderImageTests {

    @Test
    public void providesAnIconForEachElementKind() {
        var sysml = SysmlFactory.eINSTANCE;
        var elements = List.of(sysml.createAssertConstraintUsage(), sysml.createCalculationDefinition(), sysml.createPredicate(), sysml.createDisjoining(),
                sysml.createUnioning(), sysml.createFeatureInverting(), sysml.createNullExpression(), sysml.createClass(), sysml.createLiteralRational());
        var adapterFactory = new SysmlItemProviderAdapterFactory();
        try {
            for (var element : elements) {
                var provider = (IItemLabelProvider) adapterFactory.adapt(element, IItemLabelProvider.class);
                assertThat(provider.getImage(element)).asString().endsWith("/" + element.eClass().getName() + ".svg");
            }
        } finally {
            adapterFactory.dispose();
        }
    }
}

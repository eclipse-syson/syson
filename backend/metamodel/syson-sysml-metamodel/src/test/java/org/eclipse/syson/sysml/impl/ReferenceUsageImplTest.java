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
package org.eclipse.syson.sysml.impl;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.fail;

import org.eclipse.emf.common.util.EList;
import org.eclipse.syson.sysml.AcceptActionUsage;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureDirectionKind;
import org.eclipse.syson.sysml.ReferenceUsage;
import org.eclipse.syson.sysml.TransitionFeatureKind;
import org.eclipse.syson.sysml.TransitionFeatureMembership;
import org.eclipse.syson.sysml.TransitionUsage;
import org.eclipse.syson.sysml.util.ModelBuilder;
import org.junit.jupiter.api.Test;

/**
 * Tests how a reference usage gets its name in a transition.
 *
 * @author cbrun
 */
public class ReferenceUsageImplTest {

    @Test
    public void secondInputTakesItsNameFromTheTriggerPayload() {
        var builder = new ModelBuilder();
        var transition = new TransitionUsageImpl() {
            @Override
            public EList<Feature> getParameter() {
                return fail("Naming the second input needs only the owned input parameters");
            }
        };
        var firstInput = builder.createInWithName(ReferenceUsage.class, transition, "first");
        firstInput.setDirection(FeatureDirectionKind.IN);
        var output = builder.createInWithName(ReferenceUsage.class, transition, "output");
        output.setDirection(FeatureDirectionKind.OUT);
        var secondInput = builder.createInWithName(ReferenceUsage.class, transition, null);
        secondInput.setDirection(FeatureDirectionKind.IN);

        var triggerMembership = builder.create(TransitionFeatureMembership.class);
        triggerMembership.setKind(TransitionFeatureKind.TRIGGER);
        transition.getOwnedRelationship().add(triggerMembership);
        var trigger = builder.createInWithName(AcceptActionUsage.class, triggerMembership, null);
        var payload = builder.createInWithName(ReferenceUsage.class, trigger, "payload");
        payload.setDirection(FeatureDirectionKind.OUT);

        assertSame(payload, secondInput.namingFeature());
    }

    @Test
    public void soleInputKeepsTheNameOfItsRedefinedFeature() {
        var builder = new ModelBuilder();
        var transition = builder.create(TransitionUsage.class);
        var input = builder.createInWithName(ReferenceUsage.class, transition, null);
        input.setDirection(FeatureDirectionKind.IN);
        var redefined = builder.createInWithName(ReferenceUsage.class, null, "original");
        builder.addRedefinition(input, redefined);

        assertSame(redefined, input.namingFeature());
    }
}

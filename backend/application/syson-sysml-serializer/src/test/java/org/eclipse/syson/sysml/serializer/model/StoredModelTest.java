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
package org.eclipse.syson.sysml.serializer.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.omg.sysml.lang.sysml.ActionUsage;
import org.omg.sysml.lang.sysml.Feature;
import org.omg.sysml.lang.sysml.FeatureChaining;
import org.omg.sysml.lang.sysml.PerformActionUsage;
import org.omg.sysml.lang.sysml.ReferenceSubsetting;
import org.omg.sysml.lang.sysml.SysMLFactory;
import org.omg.sysml.logic.SysMLLogicStandaloneSetup;

/**
 * Reads stored model values without failing on absent elements.
 *
 * @author <a href="mailto:cedric.brun@obeo.fr">Cedric Brun</a>
 */
class StoredModelTest {

    static {
        SysMLLogicStandaloneSetup.doSetup();
    }

    /** Like their neighbours, the ownership and member-name queries must answer {@code null} for a missing element. */
    @Test
    void answersNullForMissingElements() {
        assertNull(new StoredModel().memberName(null));
        assertNull(new StoredModel().memberShortName(null));
        assertNull(new StoredModel().owner(null));
        assertNull(new StoredModel().owningNamespace(null));
        assertNull(new StoredModel().owningType(null));
    }

    /**
     * An unnamed perform action usage is named after the action it performs, also when its reference subsetting does
     * not store its referencing end, as in a model projected from SysON: {@code perform massTests;} is named
     * {@code massTests}, and {@code perform massTests.weighVehicle;} {@code weighVehicle}.
     */
    @Test
    void namesPerformActionUsagesAfterThePerformedAction() {
        ActionUsage massTests = this.action("massTests");
        ActionUsage weighVehicle = this.action("weighVehicle");

        assertEquals("massTests", new StoredModel().name(this.perform(massTests)));

        Feature chain = SysMLFactory.eINSTANCE.createFeature();
        for (ActionUsage chained : new ActionUsage[] { massTests, weighVehicle }) {
            FeatureChaining chaining = SysMLFactory.eINSTANCE.createFeatureChaining();
            chaining.setChainingFeature(chained);
            chain.getOwnedRelationship().add(chaining);
        }
        PerformActionUsage chainedPerform = this.perform(chain);
        chainedPerform.getOwnedReferenceSubsetting().getOwnedRelatedElement().add(chain);
        assertEquals("weighVehicle", new StoredModel().name(chainedPerform));

        assertNull(new StoredModel().name(SysMLFactory.eINSTANCE.createPerformActionUsage()));
    }

    private ActionUsage action(String name) {
        ActionUsage action = SysMLFactory.eINSTANCE.createActionUsage();
        action.setDeclaredName(name);
        return action;
    }

    private PerformActionUsage perform(Feature performed) {
        PerformActionUsage perform = SysMLFactory.eINSTANCE.createPerformActionUsage();
        ReferenceSubsetting subsetting = SysMLFactory.eINSTANCE.createReferenceSubsetting();
        subsetting.setReferencedFeature(performed);
        perform.getOwnedRelationship().add(subsetting);
        return perform;
    }
}

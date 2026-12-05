/*******************************************************************************
 * Copyright (c) 2024, 2026 Obeo.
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
package org.eclipse.syson.sysml.metamodel.helper;

import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toSet;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.eclipse.emf.common.util.BasicEList;
import org.eclipse.emf.common.util.EList;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.util.EcoreEList;
import org.eclipse.syson.sysml.Conjugation;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Import;
import org.eclipse.syson.sysml.Membership;
import org.eclipse.syson.sysml.MembershipImport;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.NamespaceImport;
import org.eclipse.syson.sysml.Specialization;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.VisibilityKind;

/**
 * Object in charge of computing.
 * <ul>
 * <li>visibleMemberships</li>
 * <li>inheritedMemberships</li>
 * <li>importedMemberships</li>
 * </ul>
 *
 * @param <T>
 *            the type on which to apply the computation
 * @author Arthur Daussy
 */
public class MembershipComputer<T extends Element> {

    private final Set<Element> visited;

    private final T sourceElement;

    private final boolean keepRedefined;

    public MembershipComputer(T sourceElement, EList<? extends Namespace> excluded) {
        this(sourceElement, excluded, false);
    }

    private MembershipComputer(T sourceElement, EList<? extends Namespace> excluded, boolean keepRedefined) {
        this.visited = excluded.stream().collect(toSet());
        this.sourceElement = sourceElement;
        this.keepRedefined = keepRedefined;
    }

    /**
     * Collects inherited memberships from ancestor declarations to more specific declarations, including
     * sources hidden by redefinition. Use these candidates for ordering effective memberships.
     */
    public static List<Membership> inheritedMembershipsInDeclarationOrder(Type type) {
        return new MembershipComputer<>(type, new BasicEList<>(), true).inheritedMemberships();
    }

    public EList<Membership> visibleMemberships(boolean isRecursive, boolean includeAll, boolean includeProtectedInherited) {
        if (this.sourceElement instanceof Namespace namespace) {
            return this.visibleMemberships(namespace, isRecursive, includeAll, includeProtectedInherited);
        } else {
            return new BasicEList<>();
        }
    }

    /**
     * Collects visible memberships, applying name hiding only to imported memberships.
     *
     * @param self the namespace to inspect
     * @param isRecursive whether nested namespaces are included
     * @param includeAll whether non-public memberships are included
     * @param includeProtectedInherited whether protected inherited memberships are included
     * @return the visible memberships, preserving semantic homonyms
     */
    private EList<Membership> visibleMemberships(Namespace self, boolean isRecursive, boolean includeAll, boolean includeProtectedInherited) {
        if (this.visited.contains(self)) {
            return new BasicEList<>();
        }

        // Protected against infinite loop while iterating on imported/inherited elements
        this.visited.add(self);

        List<Membership> directMemberships = self.getOwnedMembership().stream()
                .filter(m -> includeAll || m.getVisibility() == VisibilityKind.PUBLIC)
                .collect(toList());
        var ownedImports = self.getOwnedImport();
        if (!ownedImports.isEmpty()) {
            NameConflictingFilter nameConflictingFilter = new NameConflictingFilter();
            nameConflictingFilter.fillUsedNames(directMemberships);
            ownedImports.stream()
                    .filter(m -> includeAll || m.getVisibility() == VisibilityKind.PUBLIC)
                    .flatMap(imp -> this.importedMemberships(imp).stream())
                    .filter(nameConflictingFilter)
                    .forEach(directMemberships::add);
        }

        if (self instanceof Type type) {

            List<Membership> inherited = this.inheritedMemberships(type).stream()
                    .filter(rel -> includeAll || (includeProtectedInherited && rel.getVisibility() == VisibilityKind.PROTECTED) || rel.getVisibility() == VisibilityKind.PUBLIC)
                    .toList();
            if (this.keepRedefined) {
                directMemberships.addAll(0, inherited);
            } else {
                directMemberships.addAll(inherited);
            }

        }

        BasicEList<Membership> visibleMemberships = new BasicEList<>(directMemberships);

        if (isRecursive) {
            List<Membership> recursiveMembers = new BasicEList<>();
            for (Membership m : visibleMemberships) {
                if (m.getMemberElement() instanceof Namespace subNamespace) {
                    if (!visibleMemberships.contains(subNamespace)) {
                        recursiveMembers.addAll(this.visibleMemberships(subNamespace, isRecursive, includeAll, includeProtectedInherited));
                    }
                }
            }
            visibleMemberships.addAll(recursiveMembers);
        }

        return visibleMemberships;
    }

    public <T extends Namespace> EList<Membership> inheritedMemberships() {
        if (this.sourceElement instanceof Type type) {
            return this.inheritedMemberships(type);
        } else {
            return new BasicEList<>();
        }
    }

    /**
     * Collects inherited memberships, removing semantic redefinitions rather than same-name features.
     *
     * @param self the inheriting type
     * @return the inherited memberships, keeping redefined sources only when computing declaration order
     */
    private <T extends Namespace> EList<Membership> inheritedMemberships(Type self) {
        this.visited.add(self);
        Conjugation conjugator = self.getOwnedConjugator();
        List<Membership> conjugatedMemberships = List.of();
        if (conjugator != null) {
            Type type = conjugator.getOriginalType();
            if (type != null) {
                conjugatedMemberships = this.visibleMemberships(type, false, true, true);
            }
        }

        List<Membership> generalMemberships = new BasicEList<>();
        for (Specialization specialization : self.getOwnedSpecialization()) {
            Type general = specialization.getGeneral();
            if (general != null && !this.visited.contains(general)) {
                generalMemberships.addAll(this.visibleMemberships(general, false, true, true));
            }
        }

        EList<Membership> candidates = new BasicEList<>();
        Stream.concat(conjugatedMemberships.stream(), generalMemberships.stream())
                // Also inherit protected memberships
                .filter(rel -> rel.getVisibility() != VisibilityKind.PRIVATE)
                .forEach(candidates::add);
        EList<Membership> inherited = candidates;
        if (!this.keepRedefined) {
            inherited = self.removeRedefinedFeatures(candidates);
        }
        Membership[] data = inherited.toArray(Membership[]::new);
        return new EcoreEList.UnmodifiableEList<>((InternalEObject) self, SysmlPackage.eINSTANCE.getType_InheritedMembership(), data.length, data);
    }

    public EList<Membership> importedMemberships() {
        if (this.sourceElement instanceof Import imp) {
            return this.importedMemberships(imp);
        } else {
            return new BasicEList<>();
        }
    }

    private EList<Membership> importedMemberships(Import self) {
        EList<Membership> importedMemberships = new BasicEList<>();
        if (self instanceof NamespaceImport nmImport) {
            importedMemberships = this.importedMemberships(nmImport);
        } else if (self instanceof MembershipImport msImport) {
            importedMemberships = this.importedMemberships(msImport);
        }
        return importedMemberships;
    }

    private EList<Membership> importedMemberships(MembershipImport msImport) {
        BasicEList<Membership> importedMemberships = new BasicEList<>();
        Membership membership = msImport.getImportedMembership();
        if (membership != null) {
            Element member = membership.getMemberElement();
            if (member != null) {
                if (!msImport.isIsRecursive() || !(member instanceof Namespace)) {
                    importedMemberships.add(membership);
                } else if (member instanceof Namespace namespace) {
                    if (!this.visited.contains(namespace)) {
                        importedMemberships.add(membership);
                        importedMemberships.addAll(this.visibleMemberships(namespace, msImport.isIsRecursive(), msImport.isIsImportAll(), false));
                    }
                }
            }
        }
        return importedMemberships;
    }

    private EList<Membership> importedMemberships(NamespaceImport self) {
        Namespace aImportedNamespace = self.getImportedNamespace();
        BasicEList<Membership> result = new BasicEList<>();
        if (aImportedNamespace != null && !this.visited.contains(aImportedNamespace)) {
            result.addAll(this.visibleMemberships(aImportedNamespace, self.isIsRecursive(), self.isIsImportAll(), false));
        }
        return result;
    }
}

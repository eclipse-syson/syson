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
package org.eclipse.syson.sysml.parser.internal;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

import org.antlr.v4.runtime.ParserRuleContext;
import org.eclipse.emf.common.util.BasicDiagnostic;
import org.eclipse.emf.common.util.Diagnostic;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.util.InternalEList;
import org.eclipse.syson.sysml.parser.DanglingLink;
import org.eclipse.syson.sysml.parser.adapter.CommentAdapter;
import org.eclipse.syson.sysml.parser.adapter.ITextAdapter;

/**
 * Builds an {@link EObject} using a supplied creation or restart operation.
 *
 * @author <a href="mailto:yvan.lussaud@obeo.fr">Yvan Lussaud</a>
 */
public class ObjectContext implements IEObjectContext {

    /**
     * Operand consumed by the parent when a numeric literal could not be converted.
     */
    static final Object MISSING_LITERAL = new Object();

    /**
     * IOperator interface used to implement set, add, ...
     *
     * @author <a href="mailto:yvan.lussaud@obeo.fr">Yvan Lussaud</a>
     */
    private interface IOperator {

        /**
         * Executes the operator.
         *
         * @param eObject
         *            the context {@link EObject}
         * @param operandStack
         *            the operand stack
         * @param manySettingsHolder
         *            the mapping of {@link EStructuralFeature#isMany() many} {@link EStructuralFeature} to the
         *            {@link List} of values
         * @param manyLinkSettingsHolder
         *            the mapping of {@link EStructuralFeature#isMany() many} not {@link EReference#isContainment()}
         *            containment {@link EReference} to the targeted {@link EClass} to the {@link List} of symbols
         * @param textAdapted
         *            the {@link Set} of {@link EObject} with {@link ITextAdapter}
         */
        void exec(EObject eObject, Deque<Object> operandStack, Map<EStructuralFeature, List<Object>> manySettingsHolder, List<DanglingLink> danglingLinks,
                Map<EReference, Map<EClass, List<String>>> manyLinkSettingsHolder, Set<EObject> textAdapted);

    }

    /**
     * The {@link IOperator} stack.
     *
     */
    private final Deque<IOperator> operatorStack = new ArrayDeque<>();

    /**
     * The {@link ParserRuleContext} that initiated this context.
     */
    private final ParserRuleContext ruleContext;

    private final Supplier<EObject> eObjectProvider;

    /**
     * Whether this context creates a new object ({@code true}) or resumes an existing operand ({@code false}).
     * Error recovery uses this distinction to mark a newly created object as an empty recovery result when parsing
     * fails before any deferred operations are recorded, while preserving an existing object resumed by this context.
     * The supplier determines which object is returned; this flag only describes the context's role in recovery.
     */
    private final boolean newObject;

    /**
     * The operand stack.
     */
    private final Deque<Object> operandStack;

    /**
     * The {@link List} of {@link DanglingLink}.
     */
    private final List<DanglingLink> danglingLinks;

    /**
     * The {@link Set} of {@link EObject} with a {@link ITextAdapter}.
     */
    private final Set<EObject> textAdapted;

    /**
     * The internal {@link Diagnostic} {@link List}.
     */
    private final List<Diagnostic> internalDiagnostics;

    /**
     * Constructor.
     *
     * @param ruleContext
     *            the current {@link ParserRuleContext}.
     * @param operandStack
     *            the operand stack
     * @param danglingLinks
     *            the {@link List} of {@link DanglingLink}
     * @param textAdapted
     *            {@link Set} of {@link EObject} with {@link ITextAdapter}
     * @param internalDiagnostics
     *            the internal {@link Diagnostic} {@link List}
     * @param eObjectProvider
     *            creates the object or returns the object being restarted
     * @param newObject
     *            whether this context creates a new object
     */
    public ObjectContext(ParserRuleContext ruleContext, Deque<Object> operandStack, List<DanglingLink> danglingLinks, Set<EObject> textAdapted, List<Diagnostic> internalDiagnostics, Supplier<EObject> eObjectProvider, boolean newObject) {
        this.ruleContext = ruleContext;
        this.eObjectProvider = Objects.requireNonNull(eObjectProvider);
        this.newObject = newObject;
        this.operandStack = operandStack;
        this.danglingLinks = danglingLinks;
        this.textAdapted = textAdapted;
        this.internalDiagnostics = internalDiagnostics;
    }

    /**
     * Gets the {@link ParserRuleContext} that initiated this context.
     *
     * @return the {@link ParserRuleContext} that initiated this context
     */
    public ParserRuleContext getRuleContext() {
        return this.ruleContext;
    }

    /**
     * Tests whether parsing recorded any assignments or adapters for this object.
     *
     * @return whether deferred operations exist
     */
    boolean hasDeferredOperations() {
        return !this.operatorStack.isEmpty();
    }

    // Any EMF setter or notification listener can fail; all failures must undo the transaction.
    @SuppressWarnings("checkstyle:IllegalCatch")
    /**
     * {@inheritDoc}
     */
    @Override
    public EObject createEObject() {
        EObject res = this.eObjectProvider.get();

        Iterator<IOperator> it = this.operatorStack.descendingIterator();
        Map<EStructuralFeature, List<Object>> manySettingsHolder = new HashMap<>();
        Map<EReference, Map<EClass, List<String>>> manyLinkSettingsHolder = new LinkedHashMap<>();
        while (it.hasNext()) {
            try {
                it.next().exec(res, this.operandStack, manySettingsHolder, this.danglingLinks, manyLinkSettingsHolder, this.textAdapted);
            } catch (IllegalArgumentException | IllegalStateException | IndexOutOfBoundsException | NoSuchElementException | NullPointerException | ClassCastException
                    | UnsupportedOperationException e) {
                BasicDiagnostic diagnostic = new BasicDiagnostic(Diagnostic.ERROR, null, 0, e.getMessage(), new Object[] { e });
                this.internalDiagnostics.add(diagnostic);
            }
        }

        for (Entry<EStructuralFeature, List<Object>> entry : manySettingsHolder.entrySet()) {
            EStructuralFeature feature = entry.getKey();
            try {
                // Parser actions consume each newly created contained object once, so these
                // values are unique by construction. Skip EMF's redundant duplicate scan.
                @SuppressWarnings({ "rawtypes", "unchecked" })
                InternalEList<Object> values = (InternalEList<Object>) res.eGet(feature);
                values.addAllUnique(entry.getValue());
            } catch (IllegalArgumentException | IllegalStateException | IndexOutOfBoundsException | NoSuchElementException | NullPointerException | ClassCastException
                    | UnsupportedOperationException | ArrayStoreException e) {
                BasicDiagnostic diagnostic = new BasicDiagnostic(Diagnostic.ERROR, null, 0, e.getMessage(), new Object[] { e });
                this.internalDiagnostics.add(diagnostic);
            }
        }

        for (Entry<EReference, Map<EClass, List<String>>> referenceEntry : manyLinkSettingsHolder.entrySet()) {
            for (Entry<EClass, List<String>> eClsEntry : referenceEntry.getValue().entrySet()) {
                this.danglingLinks.add(new DanglingLink(res, referenceEntry.getKey(), eClsEntry.getKey(), eClsEntry.getValue()));
            }
        }

        return res;
    }

    /**
     * Tells whether this context creates an object rather than restarting an existing operand.
     *
     * @return whether the object is new
     */
    public boolean isNewObject() {
        return this.newObject;
    }

    /**
     * Pushes the given {@link IOperator}.
     *
     * @param operator
     *            the {@link IOperator}
     */
    private void pushOperator(IOperator operator) {
        this.operatorStack.addLast(operator);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void set(EStructuralFeature feature) {
        IOperator operator = (eObject, stack, manySettingsHolder, pendingLinks, manyLinkSettingsHolder, adaptedElements) -> this.set(feature, stack, eObject);
        this.pushOperator(operator);
    }

    /**
     * Assigns a stored value to a feature.
     *
     * @param feature
     *            the feature to populate
     * @param stack
     *            the operand stack containing the pending value
     * @param eObject
     *            the object being built
     */
    private void set(EStructuralFeature feature, Deque<Object> stack, EObject eObject) {
        Object value = stack.removeLast();
        if (value != MISSING_LITERAL) {
            eObject.eSet(feature, value);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void set(EStructuralFeature feature, Object value) {
        IOperator operator = (eObject, stack, manySettingsHolder, pendingLinks, manyLinkSettingsHolder, adaptedElements) -> this.set(feature, value, eObject);
        this.pushOperator(operator);
    }

    /**
     * Assigns a stored value to a feature.
     *
     * @param feature
     *            the feature to populate
     * @param value
     *            the value or unresolved name to record
     * @param eObject
     *            the object being built
     */
    private void set(EStructuralFeature feature, Object value, EObject eObject) {
        eObject.eSet(feature, value);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void add(EStructuralFeature feature) {
        IOperator operator = (eObject, stack, manySettingsHolder, pendingLinks, manyLinkSettingsHolder, adaptedElements) -> this.add(feature, stack, manySettingsHolder);
        this.pushOperator(operator);
    }

    /**
     * Collects a value for a many-valued feature.
     *
     * @param feature
     *            the feature to populate
     * @param stack
     *            the operand stack containing the pending value
     * @param manySettingsHolder
     *            pending values grouped by many-valued feature
     */
    private void add(EStructuralFeature feature, Deque<Object> stack, Map<EStructuralFeature, List<Object>> manySettingsHolder) {
        Object value = stack.removeLast();
        if (value != MISSING_LITERAL) {
            this.add(feature, value, manySettingsHolder);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void add(EStructuralFeature feature, Object value) {
        IOperator operator = (eObject, stack, manySettingsHolder, pendingLinks, manyLinkSettingsHolder, adaptedElements) -> this.add(feature, value, manySettingsHolder);
        this.pushOperator(operator);
    }

    /**
     * Collects a value for a many-valued feature.
     *
     * @param feature
     *            the feature to populate
     * @param value
     *            the value or unresolved name to record
     * @param manySettingsHolder
     *            pending values grouped by many-valued feature
     */
    private void add(EStructuralFeature feature, Object value, Map<EStructuralFeature, List<Object>> manySettingsHolder) {
        manySettingsHolder.computeIfAbsent(feature, f -> new LinkedList<>()).add(0, value);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setLink(EReference reference, EClass eClass) {
        IOperator operator = (eObject, stack, manySettingsHolder, pendingLinks, manyLinkSettingsHolder, adaptedElements) -> this.setLink(reference, eClass, stack, eObject, pendingLinks);
        this.pushOperator(operator);
    }

    /**
     * Records a single unresolved reference.
     *
     * @param reference
     *            the reference to populate
     * @param eClass
     *            the expected target class
     * @param stack
     *            the operand stack containing the pending value
     * @param eObject
     *            the object being built
     * @param pendingLinks
     *            the unresolved references collected during parsing
     */
    private void setLink(EReference reference, EClass eClass, Deque<Object> stack, EObject eObject, List<DanglingLink> pendingLinks) {
        String value = (String) stack.removeLast();
        pendingLinks.add(new DanglingLink(eObject, reference, eClass, Collections.singletonList(value)));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setLink(EReference reference, EClass eClass, String value) {
        IOperator operator = (eObject, stack, manySettingsHolder, pendingLinks, manyLinkSettingsHolder, adaptedElements) -> this.setLink(reference, eClass, value, eObject, pendingLinks);
        this.pushOperator(operator);
    }

    /**
     * Records a single unresolved reference.
     *
     * @param reference
     *            the reference to populate
     * @param eClass
     *            the expected target class
     * @param value
     *            the value or unresolved name to record
     * @param eObject
     *            the object being built
     * @param pendingLinks
     *            the unresolved references collected during parsing
     */
    private void setLink(EReference reference, EClass eClass, String value, EObject eObject, List<DanglingLink> pendingLinks) {
        pendingLinks.add(new DanglingLink(eObject, reference, eClass, Collections.singletonList(value)));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void addLink(EReference reference, EClass eClass) {
        IOperator operator = (eObject, stack, manySettingsHolder, pendingLinks, manyLinkSettingsHolder, adaptedElements) -> this.addLink(reference, eClass, stack, manyLinkSettingsHolder);
        this.pushOperator(operator);
    }

    /**
     * Collects names for a many-valued unresolved reference.
     *
     * @param reference
     *            the reference to populate
     * @param eClass
     *            the expected target class
     * @param stack
     *            the operand stack containing the pending value
     * @param manyLinkSettingsHolder
     *            pending names grouped by reference and target class
     */
    private void addLink(EReference reference, EClass eClass, Deque<Object> stack, Map<EReference, Map<EClass, List<String>>> manyLinkSettingsHolder) {
        String value = (String) stack.removeLast();
        manyLinkSettingsHolder.computeIfAbsent(reference, f -> new LinkedHashMap<>()).computeIfAbsent(eClass, eCls -> new LinkedList<>()).add(0, value);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void addLink(EReference reference, EClass eClass, String value) {
        IOperator operator = (eObject, stack, manySettingsHolder, pendingLinks, manyLinkSettingsHolder, adaptedElements) -> this.addLink(reference, eClass, value, manyLinkSettingsHolder);
        this.pushOperator(operator);
    }

    /**
     * Collects names for a many-valued unresolved reference.
     *
     * @param reference
     *            the reference to populate
     * @param eClass
     *            the expected target class
     * @param value
     *            the value or unresolved name to record
     * @param manyLinkSettingsHolder
     *            pending names grouped by reference and target class
     */
    private void addLink(EReference reference, EClass eClass, String value, Map<EReference, Map<EClass, List<String>>> manyLinkSettingsHolder) {
        manyLinkSettingsHolder.computeIfAbsent(reference, f -> new LinkedHashMap<>()).computeIfAbsent(eClass, eCls -> new LinkedList<>()).add(0, value);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void attach(ITextAdapter adapter) {
        IOperator operator = (eObject, stack, manySettingsHolder, pendingLinks, manyLinkSettingsHolder, adaptedElements) -> this.attach(eObject, adaptedElements, adapter);
        this.pushOperator(operator);
    }

    /**
     * Attaches syntax metadata to the object.
     *
     * @param eObject
     *            the object being built
     * @param adaptedElements
     *            the objects carrying syntax adapters
     * @param adapter
     *            the syntax adapter to attach
     * @return the attached adapter
     */
    private Object attach(EObject eObject, Set<EObject> adaptedElements, ITextAdapter adapter) {
        adaptedElements.add(eObject);
        return eObject.eAdapters().add(adapter);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void attachCommentAdapter(CommentAdapter adapter) {
        IOperator operator = (eObject, stack, manySettingsHolder, pendingLinks, manyLinkSettingsHolder, adaptedElements) -> eObject.eAdapters().add(adapter);
        this.pushOperator(operator);
    }

}

/*
 * Copyright 2004-2025 H2 Group. Multiple-Licensed under the MPL 2.0,
 * and the EPL 1.0 (https://h2database.com/html/license.html).
 * Initial Developer: H2 Group
 */
package org.h2.mvstore;

import org.h2.mvstore.Page.PageReference;
import org.h2.store.fs.FileUtils;
import org.h2.test.TestBase;

/**
 * Deterministic, single-threaded characterization of the functional contract
 * of {@link PageReference}: a saved page's position must remain correct
 * after {@link PageReference#clearPageReference()} drops the in-memory page,
 * an unsaved page must never be dropped, and {@link PageReference#empty()}
 * returns a singleton. This test runs on one thread and does not exercise or
 * prove the concurrent memory-visibility (release/acquire) guarantees that
 * the underlying "Position 0" race fix relies on; it only locks the plain
 * before/after values that any implementation of the contract must produce.
 */
public class TestPageReference extends TestBase {

    /**
     * Run just this test.
     *
     * @param a ignored
     */
    public static void main(String... a) throws Exception {
        TestBase.createCaller().init().testFromMain();
    }

    @Override
    public void test() throws Exception {
        testGetPageReturnsWrappedPage();
        testClearPageReferenceClearsSavedPage();
        testClearPageReferenceKeepsUnsavedPage();
        testResetPosIsNoopWhenPageIsNull();
        testEmptySingleton();
    }

    private void testGetPageReturnsWrappedPage() {
        String fileName = "memFS:" + getTestName();
        FileUtils.delete(fileName);
        try (MVStore store = new MVStore.Builder().fileName(fileName).open()) {
            Page<Integer, Integer> root = createSavedRootPage(store);
            PageReference<Integer, Integer> ref = new PageReference<>(root);

            assertTrue(ref.getPage() == root);
            assertLongEquals(root.getPos(), ref.getPos());
        } finally {
            FileUtils.delete(fileName);
        }
    }

    private void testClearPageReferenceClearsSavedPage() {
        String fileName = "memFS:" + getTestName();
        FileUtils.delete(fileName);
        try (MVStore store = new MVStore.Builder().fileName(fileName).open()) {
            Page<Integer, Integer> root = createSavedRootPage(store);
            long expectedPos = root.getPos();
            assertTrue(root.isSaved());

            PageReference<Integer, Integer> ref = new PageReference<>(root);
            ref.clearPageReference();

            // the page reference is dropped, but the position it was saved at
            // must remain intact so that a reader that later sees page == null
            // never mistakes it for an unsaved position (0)
            assertNull(ref.getPage());
            assertLongEquals(expectedPos, ref.getPos());
        } finally {
            FileUtils.delete(fileName);
        }
    }

    private void testClearPageReferenceKeepsUnsavedPage() {
        String fileName = "memFS:" + getTestName();
        FileUtils.delete(fileName);
        try (MVStore store = new MVStore.Builder().fileName(fileName).open()) {
            MVMap<Integer, Integer> map = store.openMap("data");
            Page<Integer, Integer> unsaved = Page.createEmptyLeaf(map);
            assertTrue(!unsaved.isSaved());

            PageReference<Integer, Integer> ref = new PageReference<>(unsaved);
            ref.clearPageReference();

            // an unsaved page must never be dropped, as it is the only copy
            assertTrue(ref.getPage() == unsaved);
            assertLongEquals(0L, ref.getPos());
        } finally {
            FileUtils.delete(fileName);
        }
    }

    private void testResetPosIsNoopWhenPageIsNull() {
        PageReference<Integer, Integer> ref = PageReference.empty();
        ref.resetPos();
        assertLongEquals(0L, ref.getPos());
        assertNull(ref.getPage());
    }

    private void testEmptySingleton() {
        PageReference<Integer, Integer> empty = PageReference.empty();
        PageReference<Integer, Integer> empty2 = PageReference.empty();
        assertNull(empty.getPage());
        assertLongEquals(0L, empty.getPos());
        assertTrue(empty == empty2);
    }

    private void assertLongEquals(long expected, long actual) {
        assertTrue("expected: " + expected + " actual: " + actual, expected == actual);
    }

    private static Page<Integer, Integer> createSavedRootPage(MVStore store) {
        MVMap<Integer, Integer> map = store.openMap("data");
        for (int i = 0; i < 50; i++) {
            map.put(i, i * 10);
        }
        store.commit();
        Page<Integer, Integer> root = map.getRootPage();
        assert root.isSaved();
        return root;
    }
}

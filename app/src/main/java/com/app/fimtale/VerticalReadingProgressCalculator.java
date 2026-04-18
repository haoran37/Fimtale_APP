package com.app.fimtale;

import android.content.Context;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.SparseIntArray;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

final class VerticalReadingProgressCalculator {
    enum PageKind {
        TEXT,
        IMAGE,
        COMMENT,
        CONTROL
    }

    static final class ScrollTarget {
        final int position;
        final int offset;

        ScrollTarget(int position, int offset) {
            this.position = position;
            this.offset = offset;
        }
    }

    private static final long IMAGE_PROGRESS_UNITS = 600L;
    private static final int EDGE_TOLERANCE_DP = 8;

    private final Context context;
    private final RecyclerView recyclerView;
    private final SparseIntArray estimatedHeights = new SparseIntArray();
    private final SparseIntArray measuredHeights = new SparseIntArray();
    private final SparseIntArray pageKinds = new SparseIntArray();
    private final SparseIntArray progressableFlags = new SparseIntArray();
    private final SparseIntArray progressUnits = new SparseIntArray();

    private float fontSizeSp = 20f;
    private float lineSpacing = 1.4f;
    private int itemCount = 0;

    VerticalReadingProgressCalculator(@NonNull Context context, @NonNull RecyclerView recyclerView) {
        this.context = context;
        this.recyclerView = recyclerView;
    }

    void setTextConfig(float fontSizeSp, float lineSpacing) {
        this.fontSizeSp = fontSizeSp;
        this.lineSpacing = lineSpacing;
    }

    void clear() {
        estimatedHeights.clear();
        measuredHeights.clear();
        pageKinds.clear();
        progressableFlags.clear();
        progressUnits.clear();
        itemCount = 0;
    }

    void addItem(int position, @NonNull PageKind kind, String content, boolean countsTowardProgress) {
        itemCount = Math.max(itemCount, position + 1);
        pageKinds.put(position, kind.ordinal());
        progressableFlags.put(position, countsTowardProgress ? 1 : 0);
        progressUnits.put(position, countsTowardProgress ? computeProgressUnits(kind, content) : 0);
        estimatedHeights.put(position, estimateItemHeight(kind, content));
    }

    void recordMeasuredHeight(int position, int height) {
        if (!isProgressablePosition(position) || height <= 0) return;

        int previousHeight = measuredHeights.get(position, -1);
        if (previousHeight == height) return;

        measuredHeights.put(position, height);
    }

    boolean isProgressablePosition(int position) {
        return position >= 0 && position < itemCount && progressableFlags.get(position, 0) == 1;
    }

    double calculate(@NonNull LinearLayoutManager layoutManager, double fallbackProgress) {
        if (itemCount <= 0) return 0d;

        long totalProgressUnits = getTotalProgressUnits();
        if (totalProgressUnits <= 0L) return 0d;

        double maxReachableProgressUnits = getMaxReachableProgressUnits();
        if (maxReachableProgressUnits <= 0d) return 0d;

        int firstPos = layoutManager.findFirstVisibleItemPosition();
        int lastPos = layoutManager.findLastVisibleItemPosition();
        if (firstPos == RecyclerView.NO_POSITION || lastPos == RecyclerView.NO_POSITION) {
            return fallbackProgress;
        }

        int viewportTop = getViewportTop();
        int edgeTolerancePx = dpToPx(EDGE_TOLERANCE_DP);
        int firstProgressablePosition = findFirstProgressablePosition();

        View firstProgressableView = layoutManager.findViewByPosition(firstProgressablePosition);
        if (firstProgressableView != null && firstProgressableView.getTop() >= viewportTop - edgeTolerancePx) {
            return 0d;
        }

        for (int position = firstPos; position <= lastPos; position++) {
            if (!isProgressablePosition(position)) continue;

            View child = layoutManager.findViewByPosition(position);
            if (child == null) continue;
            if (child.getBottom() <= viewportTop) continue;

            double fractionInsideItem = clamp01((viewportTop - child.getTop()) / (double) Math.max(1, child.getHeight()));
            long unitsBefore = getProgressUnitsBeforePosition(position);
            long itemUnits = progressUnits.get(position, 0);
            double currentUnits = unitsBefore + fractionInsideItem * itemUnits;
            double edgeUnits = itemUnits * (edgeTolerancePx / (double) Math.max(1, child.getHeight()));

            if (currentUnits <= edgeUnits) {
                return 0d;
            }
            if (maxReachableProgressUnits - currentUnits <= edgeUnits) {
                return 1d;
            }
            return clamp01(currentUnits / maxReachableProgressUnits);
        }

        if (firstPos <= firstProgressablePosition) {
            return 0d;
        }
        return fallbackProgress;
    }

    ScrollTarget getScrollTarget(double progress01) {
        if (itemCount <= 0) {
            return new ScrollTarget(0, getViewportTop());
        }

        double clampedProgress = clamp01(progress01);
        double maxReachableProgressUnits = getMaxReachableProgressUnits();
        if (maxReachableProgressUnits <= 0d) {
            return new ScrollTarget(findFirstProgressablePosition(), getViewportTop());
        }

        int targetPosition = findPositionForProgress(clampedProgress, maxReachableProgressUnits);
        long progressUnitsBefore = getProgressUnitsBeforePosition(targetPosition);
        long targetItemUnits = progressUnits.get(targetPosition, 0);
        double targetProgressUnits = clampedProgress * maxReachableProgressUnits;
        double fractionInsideItem = targetItemUnits > 0L
                ? (targetProgressUnits - progressUnitsBefore) / (double) targetItemUnits
                : 0d;
        int offsetInsideItem = (int) Math.round(clamp01(fractionInsideItem) * getResolvedItemHeight(targetPosition));
        return new ScrollTarget(targetPosition, getViewportTop() - offsetInsideItem);
    }

    private int findPositionForProgress(double progress01, double maxReachableProgressUnits) {
        double targetProgressUnits = clamp01(progress01) * maxReachableProgressUnits;

        long accumulatedUnits = 0L;
        int lastProgressPosition = findLastProgressablePosition();
        for (int i = 0; i < itemCount; i++) {
            if (!isProgressablePosition(i)) continue;

            long itemUnits = progressUnits.get(i, 0);
            if (targetProgressUnits < accumulatedUnits + itemUnits || i == lastProgressPosition) {
                return i;
            }
            accumulatedUnits += itemUnits;
        }

        return lastProgressPosition;
    }

    private int findFirstProgressablePosition() {
        for (int i = 0; i < itemCount; i++) {
            if (isProgressablePosition(i)) {
                return i;
            }
        }
        return 0;
    }

    private int findLastProgressablePosition() {
        for (int i = itemCount - 1; i >= 0; i--) {
            if (isProgressablePosition(i)) {
                return i;
            }
        }
        return Math.max(0, itemCount - 1);
    }

    private long getTotalProgressUnits() {
        long totalUnits = 0L;
        for (int i = 0; i < itemCount; i++) {
            if (isProgressablePosition(i)) {
                totalUnits += progressUnits.get(i, 0);
            }
        }
        return totalUnits;
    }

    private long getProgressUnitsBeforePosition(int position) {
        long totalUnits = 0L;
        for (int i = 0; i < position; i++) {
            if (isProgressablePosition(i)) {
                totalUnits += progressUnits.get(i, 0);
            }
        }
        return totalUnits;
    }

    private double getMaxReachableProgressUnits() {
        long totalProgressUnits = getTotalProgressUnits();
        if (totalProgressUnits <= 0L) return 0d;

        long totalContentHeight = getContentHeight();
        int viewportHeight = getViewportHeight();
        if (totalContentHeight <= viewportHeight) {
            return totalProgressUnits;
        }

        long targetPhysicalOffset = totalContentHeight - viewportHeight;
        long accumulatedUnits = 0L;

        for (int i = 0; i < itemCount; i++) {
            if (!isProgressablePosition(i)) continue;

            int itemHeight = Math.max(1, getResolvedItemHeight(i));
            long itemUnits = progressUnits.get(i, 0);
            if (targetPhysicalOffset <= itemHeight) {
                double fractionInsideItem = clamp01(targetPhysicalOffset / (double) itemHeight);
                return accumulatedUnits + fractionInsideItem * itemUnits;
            }

            targetPhysicalOffset -= itemHeight;
            accumulatedUnits += itemUnits;
        }

        return totalProgressUnits;
    }

    private long getContentHeight() {
        long totalHeight = 0L;
        for (int i = 0; i < itemCount; i++) {
            if (isProgressablePosition(i)) {
                totalHeight += getResolvedItemHeight(i);
            }
        }
        return totalHeight;
    }

    private int getResolvedItemHeight(int position) {
        if (position < 0 || position >= itemCount) return 0;

        int measured = measuredHeights.get(position, -1);
        if (measured > 0) return measured;

        int estimated = estimatedHeights.get(position, -1);
        return Math.max(1, estimated);
    }

    private int computeProgressUnits(@NonNull PageKind kind, String content) {
        if (kind == PageKind.TEXT) {
            return Math.max(1, content != null ? content.trim().length() : 1);
        }
        if (kind == PageKind.IMAGE) {
            return (int) IMAGE_PROGRESS_UNITS;
        }
        return 1;
    }

    private int estimateItemHeight(@NonNull PageKind kind, String content) {
        switch (kind) {
            case TEXT:
                return estimateTextHeight(content);
            case IMAGE:
                return estimateImageHeight();
            case COMMENT:
                return dpToPx(360);
            case CONTROL:
            default:
                return dpToPx(60);
        }
    }

    private int estimateTextHeight(String content) {
        int contentWidth = getTextContentWidth();
        if (contentWidth <= 0) {
            return dpToPx(120);
        }

        TextPaint paint = new TextPaint();
        paint.setTextSize(fontSizeSp * context.getResources().getDisplayMetrics().scaledDensity);
        paint.setAntiAlias(true);

        String safeContent = content != null ? content : "";
        StaticLayout layout = StaticLayout.Builder.obtain(safeContent, 0, safeContent.length(), paint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, lineSpacing)
                .setIncludePad(false)
                .build();

        int bottomPadding = (int) (16 * lineSpacing * context.getResources().getDisplayMetrics().density);
        return Math.max(1, layout.getHeight() + bottomPadding);
    }

    private int estimateImageHeight() {
        int imageWidth = getImageContentWidth();
        if (imageWidth <= 0) {
            imageWidth = context.getResources().getDisplayMetrics().widthPixels - dpToPx(32);
        }
        return Math.max(dpToPx(180), (int) (imageWidth * 0.75f) + dpToPx(32));
    }

    private int getTextContentWidth() {
        int recyclerWidth = recyclerView.getWidth();
        if (recyclerWidth <= 0) {
            recyclerWidth = context.getResources().getDisplayMetrics().widthPixels;
        }
        int width = recyclerWidth - recyclerView.getPaddingLeft() - recyclerView.getPaddingRight() - dpToPx(48);
        return Math.max(1, width);
    }

    private int getImageContentWidth() {
        int recyclerWidth = recyclerView.getWidth();
        if (recyclerWidth <= 0) {
            recyclerWidth = context.getResources().getDisplayMetrics().widthPixels;
        }
        int width = recyclerWidth - recyclerView.getPaddingLeft() - recyclerView.getPaddingRight() - dpToPx(32);
        return Math.max(1, width);
    }

    private int getViewportTop() {
        return recyclerView.getPaddingTop();
    }

    private int getViewportBottom() {
        int viewportBottom = recyclerView.getHeight() - recyclerView.getPaddingBottom();
        return Math.max(getViewportTop(), viewportBottom);
    }

    private int getViewportHeight() {
        return Math.max(0, getViewportBottom() - getViewportTop());
    }

    private int dpToPx(int dp) {
        return (int) (dp * context.getResources().getDisplayMetrics().density);
    }

    private static double clamp01(double v) {
        if (v < 0d) return 0d;
        if (v > 1d) return 1d;
        return v;
    }
}

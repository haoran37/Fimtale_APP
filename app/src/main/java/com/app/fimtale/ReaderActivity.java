package com.app.fimtale;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Html;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.SparseIntArray;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.graphics.Insets;
import android.graphics.Color;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.transition.TransitionManager;
import androidx.viewpager2.widget.ViewPager2;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.request.RequestOptions;
import android.widget.ImageView;

import com.app.fimtale.adapter.CommentAdapter;
import com.app.fimtale.adapter.TopicAdapter;
import com.app.fimtale.db.CacheManager;
import com.app.fimtale.db.CachedChapter;
import com.app.fimtale.model.ChapterMenuItem;
import com.app.fimtale.model.Comment;
import com.app.fimtale.model.Topic;
import com.app.fimtale.model.TopicDetailResponse;
import com.app.fimtale.model.TopicInfo;
import com.app.fimtale.model.TopicListResponse;
import com.app.fimtale.model.TopicViewItem;
import com.app.fimtale.network.RetrofitClient;
import com.app.fimtale.utils.UserPreferences;
import android.widget.ProgressBar;

import io.noties.markwon.Markwon;
import io.noties.markwon.ext.tables.TablePlugin;
import io.noties.markwon.html.HtmlPlugin;
import io.noties.markwon.image.glide.GlideImagesPlugin;
import okhttp3.ResponseBody;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.slider.Slider;
import com.google.android.material.tabs.TabLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class ReaderActivity extends AppCompatActivity {

    public static final String EXTRA_TOPIC_ID = "topic_id";
    public static final String EXTRA_INITIAL_PROGRESS = "initial_progress";

    private ViewPager2 viewPager;
    private RecyclerView recyclerView;
    private View menuOverlay;
    private View dimLayer;
    private MaterialToolbar topToolbar;
    private LinearLayout bottomSheetContainer;
    private View bottomMenu;
    private View btnChapterList;
    private View btnSettings;
    private View guideOverlay;
    
    private View readerHeader;
    private View readerFooter;
    private TextView tvChapterTitle;
    private TextView tvChapterProgress;
    private TextView tvBatteryLevel;
    private android.widget.TextClock tcSystemTime;
    private View viewBatteryLevel;
    private ImageView ivCharging;
    private ImageView ivBatteryFrame;
    private ProgressBar scrollProgressBar;

    private BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            int batteryPct = (int) (level * 100 / (float) scale);
            if (tvBatteryLevel != null) {
                tvBatteryLevel.setText(batteryPct + "%");
            }
            if (viewBatteryLevel != null && viewBatteryLevel.getBackground() != null) {
                viewBatteryLevel.getBackground().setLevel(batteryPct * 100);
            }

            if (ivCharging != null) {
                int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                boolean isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL;
                ivCharging.setVisibility(isCharging ? View.VISIBLE : View.GONE);
            }
        }
    };

    private LinearLayout settingsPanel;
    private LinearLayout chapterListPanel;
    private RecyclerView rvChapterList;
    private Slider sliderFontSize;
    private Slider sliderLineSpacing;
    private Slider sliderBrightness;
    private TabLayout tabPageMode;
    private TabLayout tabThemeMode;

    private boolean isMenuVisible = false;
    private List<ReaderPage> pages = new ArrayList<>();
    private List<ReaderPage> verticalPages = new ArrayList<>();
    private List<Integer> chapterStartPageIndices = new ArrayList<>();
    private List<Integer> chapterVerticalIndices = new ArrayList<>();
    private List<Integer> pageStartOffsets = new ArrayList<>();
    private List<Integer> paragraphStartOffsets = new ArrayList<>();
    private SparseIntArray verticalEstimatedHeights = new SparseIntArray();
    private SparseIntArray verticalMeasuredHeights = new SparseIntArray();
    private ReaderAdapter adapter;
    private ReaderAdapter recyclerAdapter;
    private int currentTopicId;
    private int currentPostId = -1;
    private int initialTopicId;
    private int rootTopicId = -1;
    private double initialProgress = -1d;
    private double currentProgress = 0d;
    private Handler progressSaveHandler = new Handler(Looper.getMainLooper());
    private static final long PROGRESS_SAVE_INTERVAL = 30 * 1000;

    private Runnable progressSaveRunnable = new Runnable() {
        @Override
        public void run() {
            saveReadingProgress();
            progressSaveHandler.postDelayed(this, PROGRESS_SAVE_INTERVAL);
        }
    };
    private boolean initialProgressApplied = false;
    private int lastWidth = 0;
    private int lastHeight = 0;
    
    private float currentFontSize = 20f;
    private SharedPreferences prefs;
    private Insets lastSystemBars = null;
    private Markwon markwon;

    private String fullChapterContent = "加载中...";
    private String chapterTitle = "";
    private List<ChapterMenuItem> chapterList = new ArrayList<>();
    private List<ChapterMenuItem> filteredChapterList = new ArrayList<>();
    private ChapterListAdapter chapterListAdapter;
    
    private boolean isLoadingChapter = false;
    private boolean canTriggerChapterChange = false;
    private GestureDetector gestureDetector;

    private List<ContentSegment> parsedSegments = new ArrayList<>();

    private static class ContentSegment {
        int type;
        String content;
        ContentSegment(int type, String content) {
            this.type = type;
            this.content = content;
        }
    }

    private static class ReaderPage {
        static final int TYPE_TEXT = 0;
        static final int TYPE_COMMENT = 1;
        static final int TYPE_LOADING = 2;
        static final int TYPE_NEXT_CHAPTER_TRIGGER = 3;
        static final int TYPE_PREV_CHAPTER_TRIGGER = 4;
        static final int TYPE_IMAGE = 5;
        
        int type;
        String content;
        int chapterId;
        boolean countsTowardVerticalProgress;
        long verticalProgressUnits;
        
        ReaderPage(int type, String content, int chapterId) {
            this(type, content, chapterId, true, computeDefaultVerticalProgressUnits(type, content, true));
        }

        ReaderPage(int type, String content, int chapterId, boolean countsTowardVerticalProgress) {
            this(type, content, chapterId, countsTowardVerticalProgress,
                    computeDefaultVerticalProgressUnits(type, content, countsTowardVerticalProgress));
        }

        ReaderPage(int type, String content, int chapterId, boolean countsTowardVerticalProgress, long verticalProgressUnits) {
            this.type = type;
            this.content = content;
            this.chapterId = chapterId;
            this.countsTowardVerticalProgress = countsTowardVerticalProgress;
            this.verticalProgressUnits = countsTowardVerticalProgress ? Math.max(1L, verticalProgressUnits) : 0L;
        }

        private static long computeDefaultVerticalProgressUnits(int type, String content, boolean countsTowardVerticalProgress) {
            if (!countsTowardVerticalProgress) return 0L;
            if (type == TYPE_TEXT) {
                return Math.max(1L, content != null ? content.trim().length() : 1L);
            }
            if (type == TYPE_IMAGE) {
                return 600L;
            }
            return 1L;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reader);

        currentTopicId = getIntent().getIntExtra(EXTRA_TOPIC_ID, -1);
        if (currentTopicId == -1) {
            finish();
            return;
        }
        initialTopicId = currentTopicId;
        initialProgress = getIntent().getDoubleExtra(EXTRA_INITIAL_PROGRESS, -1d);
        if (initialProgress > 1d) {
            initialProgress = initialProgress / 100d;
        }
        initialProgress = clamp01(initialProgress);

        viewPager = findViewById(R.id.viewPager);
        recyclerView = findViewById(R.id.recyclerView);
        menuOverlay = findViewById(R.id.menuOverlay);
        dimLayer = findViewById(R.id.dimLayer);
        topToolbar = findViewById(R.id.topToolbar);
        bottomSheetContainer = findViewById(R.id.bottomSheetContainer);
        bottomMenu = findViewById(R.id.bottomMenu);
        btnChapterList = findViewById(R.id.btnChapterList);
        btnSettings = findViewById(R.id.btnSettings);
        guideOverlay = findViewById(R.id.guideOverlay);

        settingsPanel = findViewById(R.id.settingsPanel);
        chapterListPanel = findViewById(R.id.chapterListPanel);
        rvChapterList = findViewById(R.id.rvChapterList);
        
        readerHeader = findViewById(R.id.readerHeader);
        readerFooter = findViewById(R.id.readerFooter);
        tvChapterTitle = findViewById(R.id.tvChapterTitle);
        tvChapterProgress = findViewById(R.id.tvChapterProgress);
        tvBatteryLevel = findViewById(R.id.tvBatteryLevel);
        tcSystemTime = findViewById(R.id.tcSystemTime);
        viewBatteryLevel = findViewById(R.id.viewBatteryLevel);
        ivCharging = findViewById(R.id.ivCharging);
        
        View batteryLayout = findViewById(R.id.batteryLayout);
        if (batteryLayout instanceof ViewGroup) {
            ViewGroup batteryContainer = (ViewGroup) batteryLayout;
            for (int i = 0; i < batteryContainer.getChildCount(); i++) {
                View child = batteryContainer.getChildAt(i);
                if (child instanceof FrameLayout) {
                    FrameLayout frame = (FrameLayout) child;
                    if (frame.getChildAt(0) instanceof ImageView) {
                        ivBatteryFrame = (ImageView) frame.getChildAt(0);
                    }
                }
            }
        }
        
        scrollProgressBar = findViewById(R.id.scrollProgressBar);
        
        sliderFontSize = findViewById(R.id.sliderFontSize);
        sliderLineSpacing = findViewById(R.id.sliderLineSpacing);
        sliderBrightness = findViewById(R.id.sliderBrightness);
        tabPageMode = findViewById(R.id.tabPageMode);
        tabThemeMode = findViewById(R.id.tabThemeMode);

        markwon = Markwon.builder(this)
                .usePlugin(HtmlPlugin.create())
                .usePlugin(TablePlugin.create(this))
                .usePlugin(GlideImagesPlugin.create(this))
                .build();

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);

        ViewCompat.setOnApplyWindowInsetsListener(menuOverlay, (v, windowInsets) -> {
            Insets systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            if (systemBars.top > 0 || systemBars.bottom > 0) {
                lastSystemBars = systemBars;
            }
            
            Insets insets = (lastSystemBars != null) ? lastSystemBars : systemBars;
            
            ViewGroup.MarginLayoutParams topParams = (ViewGroup.MarginLayoutParams) topToolbar.getLayoutParams();
            topParams.topMargin = insets.top + (int)(4 * getResources().getDisplayMetrics().density);
            topToolbar.setLayoutParams(topParams);
            
            ViewGroup.MarginLayoutParams bottomParams = (ViewGroup.MarginLayoutParams) bottomSheetContainer.getLayoutParams();
            bottomParams.bottomMargin = insets.bottom + (int)(16 * getResources().getDisplayMetrics().density);
            bottomSheetContainer.setLayoutParams(bottomParams);
            
            int headerTopPadding = insets.top + (int)(12 * getResources().getDisplayMetrics().density);
            readerHeader.setPadding(
                readerHeader.getPaddingLeft(),
                headerTopPadding,
                readerHeader.getPaddingRight(),
                readerHeader.getPaddingBottom()
            );

            int footerBottomPadding = insets.bottom + (int)(8 * getResources().getDisplayMetrics().density);
            readerFooter.setPadding(
                readerFooter.getPaddingLeft(),
                readerFooter.getPaddingTop(),
                readerFooter.getPaddingRight(),
                footerBottomPadding
            );
            
            int bodyTopPadding = insets.top + (int)(50 * getResources().getDisplayMetrics().density);
            int bodyBottomPadding = insets.bottom + (int)(30 * getResources().getDisplayMetrics().density);
            viewPager.setPadding(0, bodyTopPadding, 0, bodyBottomPadding);
            recyclerView.setPadding(0, bodyTopPadding, 0, bodyBottomPadding);
            
            return windowInsets;
        });

        topToolbar.setNavigationOnClickListener(v -> finish());
        topToolbar.inflateMenu(R.menu.menu_reader);
        topToolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_info) {
                if (rootTopicId != -1) {
                    Intent intent = new Intent(this, TopicDetailActivity.class);
                    intent.putExtra(TopicDetailActivity.EXTRA_TOPIC_ID, rootTopicId);
                    startActivity(intent);
                } else {
                    Toast.makeText(this, "获取失败", Toast.LENGTH_SHORT).show();
                }
                return true;
            }
            return false;
        });
        
        dimLayer.setOnClickListener(v -> hideMenu());
        
        btnChapterList.setOnClickListener(v -> toggleChapterList());

        btnSettings.setOnClickListener(v -> toggleSettingsPanel());

        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        currentFontSize = prefs.getFloat("reader_font_size", 20f);
        boolean isVertical = prefs.getBoolean("reader_is_vertical", false);

        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerAdapter = new ReaderAdapter(verticalPages, true);
        recyclerView.setAdapter(recyclerAdapter);
        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                super.onScrollStateChanged(recyclerView, newState);
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    canTriggerChapterChange = true;
                }
            }

            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                super.onScrolled(recyclerView, dx, dy);
                if (isMenuVisible && dy != 0) {
                    hideMenu();
                }

                LinearLayoutManager layoutManager = (LinearLayoutManager) recyclerView.getLayoutManager();
                if (layoutManager == null || verticalPages.isEmpty()) return;

                updateVerticalReadingProgress(calculateVerticalReadingProgress(layoutManager));
            }
        });

        adapter = new ReaderAdapter(pages, false);
        viewPager.setAdapter(adapter);

        updateFontSize(currentFontSize);
        sliderFontSize.setValue(currentFontSize);

        float currentLineSpacing = UserPreferences.getLineSpacing(this);
        sliderLineSpacing.setValue(currentLineSpacing);
        sliderLineSpacing.addOnChangeListener((slider, value, fromUser) -> {
            if (fromUser) {
                UserPreferences.setLineSpacing(this, value);
                refreshReaderContentKeepingProgress();
            }
        });
        
        sliderBrightness.setLabelFormatter(value -> (int)(value * 100) + "%");
        
        android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
        float currentBrightness = lp.screenBrightness;
        if (currentBrightness < 0) {
            try {
                int systemBrightness = android.provider.Settings.System.getInt(getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS);
                currentBrightness = systemBrightness / 255f;
            } catch (Exception e) {
                currentBrightness = 0.5f;
            }
        }
        
        if (currentBrightness < 0.01f) currentBrightness = 0.01f;
        if (currentBrightness > 1.0f) currentBrightness = 1.0f;
        
        sliderBrightness.setValue(currentBrightness);
        
        sliderBrightness.addOnChangeListener((slider, value, fromUser) -> {
            if (fromUser) {
                android.view.WindowManager.LayoutParams layoutParams = getWindow().getAttributes();
                layoutParams.screenBrightness = value;
                getWindow().setAttributes(layoutParams);
            }
        });

        if (isVertical) {
            TabLayout.Tab tab = tabPageMode.getTabAt(1);
            if (tab != null) tab.select();
        } else {
            TabLayout.Tab tab = tabPageMode.getTabAt(0);
            if (tab != null) tab.select();
        }

        int currentTheme = UserPreferences.getReaderTheme(this);
        TabLayout.Tab themeTab = tabThemeMode.getTabAt(currentTheme);
        if (themeTab != null) themeTab.select();
        applyReaderTheme(currentTheme);

        tabThemeMode.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                int theme = tab.getPosition();
                UserPreferences.setReaderTheme(ReaderActivity.this, theme);
                applyReaderTheme(theme);
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}

            @Override
            public void onTabReselected(TabLayout.Tab tab) {}
        });

        sliderFontSize.addOnChangeListener((slider, value, fromUser) -> {
            if (fromUser) {
                currentFontSize = value;
                updateFontSize(currentFontSize);
                saveFontSize();
            }
        });

        tabPageMode.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                if (tab.getPosition() == 0) {
                    updatePageMode(false);
                    prefs.edit().putBoolean("reader_is_vertical", false).apply();
                } else {
                    updatePageMode(true);
                    prefs.edit().putBoolean("reader_is_vertical", true).apply();
                }
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}

            @Override
            public void onTabReselected(TabLayout.Tab tab) {}
        });

        viewPager.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                viewPager.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                calculatePages();
                
                if (isVertical) {
                    updatePageMode(true);
                } else {
                    updatePageMode(false);
                }

                topToolbar.setTranslationY(-topToolbar.getBottom());
                bottomSheetContainer.setTranslationY(menuOverlay.getHeight() - bottomSheetContainer.getTop());
                
                fetchChapterContent(currentTopicId);
            }
        });

        hideSystemUI();
        
        setupChapterList();
        
        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                super.onPageSelected(position);
                updateCurrentChapterFromPage(position);
                
                if (adapter != null && position < adapter.getItemCount()) {
                    int type = adapter.getItemViewType(position);
                    if (type == ReaderPage.TYPE_NEXT_CHAPTER_TRIGGER) {
                        int nextId = getNextChapterId();
                        if (nextId != -1) {
                            jumpToChapter(nextId);
                        }
                    } else if (type == ReaderPage.TYPE_PREV_CHAPTER_TRIGGER) {
                        int prevId = getPrevChapterId();
                        if (prevId != -1) {
                            jumpToChapter(prevId, true);
                        }
                    }
                }
            }

            @Override
            public void onPageScrollStateChanged(int state) {
                super.onPageScrollStateChanged(state);
                if (state == ViewPager2.SCROLL_STATE_DRAGGING && isMenuVisible) {
                    hideMenu();
                }
            }
        });

        checkAndShowGuide();
        
        IntentFilter ifilter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        registerReceiver(batteryReceiver, ifilter);
        
        progressSaveHandler.postDelayed(progressSaveRunnable, PROGRESS_SAVE_INTERVAL);

        initGestureDetector();
    }

    private void initGestureDetector() {
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                return handleSingleTap(e);
            }
            
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }
        });
    }

    private boolean handleSingleTap(MotionEvent e) {
        if (isMenuVisible) {
            hideMenu();
            return true;
        }

        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        float x = e.getRawX();
        float y = e.getRawY();

        boolean isVertical = prefs.getBoolean("reader_is_vertical", false);

        if (isVertical) {
            if (y < height * 0.3) {
                if (recyclerView != null) {
                    recyclerView.smoothScrollBy(0, -height / 2);
                }
            } else if (y > height * 0.7) {
                if (recyclerView != null) {
                    recyclerView.smoothScrollBy(0, height / 2);
                }
            } else {
                toggleMenu();
            }
        } else {
            if (x < width * 0.3) {
                if (viewPager != null) {
                    int current = viewPager.getCurrentItem();
                    if (current > 0) {
                        viewPager.setCurrentItem(current - 1, true);
                    }
                }
            } else if (x > width * 0.7) {
                if (viewPager != null) {
                    int current = viewPager.getCurrentItem();
                    if (adapter != null && current < adapter.getItemCount() - 1) {
                        viewPager.setCurrentItem(current + 1, true);
                    }
                }
            } else {
                toggleMenu();
            }
        }
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        if (isMenuVisible) {
            return super.dispatchKeyEvent(event);
        }

        int action = event.getAction();
        int keyCode = event.getKeyCode();

        switch (keyCode) {
            case android.view.KeyEvent.KEYCODE_VOLUME_UP:
                if (action == android.view.KeyEvent.ACTION_DOWN) {
                    boolean isVertical = prefs.getBoolean("reader_is_vertical", false);
                    if (isVertical) {
                        if (recyclerView != null) {
                            int scrollAmount = recyclerView.getHeight() / 2;
                            recyclerView.smoothScrollBy(0, -scrollAmount);
                        }
                    } else {
                        if (viewPager != null) {
                            int currentItem = viewPager.getCurrentItem();
                            if (currentItem > 0) {
                                viewPager.setCurrentItem(currentItem - 1, true);
                            }
                        }
                    }
                }
                return true;
            case android.view.KeyEvent.KEYCODE_VOLUME_DOWN:
                if (action == android.view.KeyEvent.ACTION_DOWN) {
                    boolean isVertical = prefs.getBoolean("reader_is_vertical", false);
                    if (isVertical) {
                        if (recyclerView != null) {
                            int scrollAmount = recyclerView.getHeight() / 2;
                            recyclerView.smoothScrollBy(0, scrollAmount);
                        }
                    } else {
                        if (viewPager != null) {
                            int currentItem = viewPager.getCurrentItem();
                            if (adapter != null && currentItem < adapter.getItemCount() - 1) {
                                viewPager.setCurrentItem(currentItem + 1, true);
                            }
                        }
                    }
                }
                return true;
        }
        
        return super.dispatchKeyEvent(event);
    }
    
    private void fetchChapterContent(int topicId) {
        fetchChapterContent(topicId, false);
    }
    
    private void fetchChapterContent(int topicId, boolean scrollToEnd) {
        if (isLoadingChapter) return;
        isLoadingChapter = true;
        canTriggerChapterChange = false;

        fullChapterContent = "加载中...";
        if (viewPager.getVisibility() == View.VISIBLE) {
            calculatePages();
        } else {
            prepareVerticalContent();
        }

        CacheManager.getInstance(this).getChapter(topicId, cached -> {
            if (cached != null) {
                applyCachedChapter(cached, scrollToEnd);
                // Load menu from cache
                CacheManager.getInstance(this).getChapterMenu(cached.rootTopicId, menu -> {
                    if (menu != null && menu.size() > 1) {
                        chapterList = menu;
                        filteredChapterList.clear();
                        for (int i = 1; i < menu.size(); i++) {
                            filteredChapterList.add(menu.get(i));
                        }
                        if (chapterListAdapter != null) {
                            chapterListAdapter.updateData(filteredChapterList);
                        }
                    }
                    preloadNextChapter();
                });
            } else {
                fetchFromNetwork(topicId, scrollToEnd);
            }
        });
    }

    private void applyCachedChapter(CachedChapter cached, boolean scrollToEnd) {
        isLoadingChapter = false;

        rootTopicId = cached.rootTopicId;
        chapterTitle = cached.title;
        currentPostId = cached.postId;
        topToolbar.setTitle(chapterTitle);
        tvChapterTitle.setText(chapterTitle);

        String content = cached.content;
        if (content != null) {
            fullChapterContent = Html.fromHtml(content, Html.FROM_HTML_MODE_COMPACT).toString();
            parseContent(content);
        } else {
            fullChapterContent = "无内容";
            parsedSegments.clear();
            parsedSegments.add(new ContentSegment(ReaderPage.TYPE_TEXT, "无内容"));
        }

        currentTopicId = cached.topicId;

        prepareVerticalContent();
        calculatePages();
        positionReader(cached.topicId, scrollToEnd);
    }

    private void positionReader(int topicId, boolean scrollToEnd) {
        if (viewPager.getVisibility() == View.VISIBLE) {
            int initialPage = 0;
            if (!pages.isEmpty() && pages.get(0).type == ReaderPage.TYPE_PREV_CHAPTER_TRIGGER) {
                initialPage = 1;
            }

            if (!scrollToEnd && shouldApplyInitialProgress(topicId)) {
                initialPage = computeTargetPagedIndex(initialProgress);
                initialProgressApplied = true;
            } else if (scrollToEnd) {
                initialPage = pages.size() - 1;
                if (initialPage > 0 && pages.get(initialPage).type == ReaderPage.TYPE_NEXT_CHAPTER_TRIGGER) {
                    initialPage--;
                }
            }

            viewPager.setCurrentItem(initialPage, false);
            updateCurrentChapterFromPage(initialPage);
        } else {
            double targetProgress = 0d;
            if (!scrollToEnd && shouldApplyInitialProgress(topicId)) {
                targetProgress = initialProgress;
                initialProgressApplied = true;
            } else if (scrollToEnd) {
                targetProgress = 1d;
            } else {
                targetProgress = 0d;
            }

            scrollVerticalToProgress(targetProgress);
        }
    }

    private void fetchFromNetwork(int topicId, boolean scrollToEnd) {
        String apiKey = UserPreferences.getApiKey(this);
        String apiPass = UserPreferences.getApiPass(this);
        String format = "md";

        RetrofitClient.getInstance().getTopicDetail(topicId, apiKey, apiPass, format).enqueue(new Callback<TopicDetailResponse>() {
            @Override
            public void onResponse(Call<TopicDetailResponse> call, Response<TopicDetailResponse> response) {
                isLoadingChapter = false;
                if (response.isSuccessful() && response.body() != null && response.body().getStatus() == 1) {
                    TopicDetailResponse data = response.body();

                    if (data.getParentInfo() != null) {
                        rootTopicId = data.getParentInfo().getId();
                    } else if (rootTopicId == -1) {
                        rootTopicId = topicId;
                    }

                    TopicInfo topic = data.getTopicInfo();

                    if (topic != null) {
                        if (data.getParentInfo() != null && topic.getId() == data.getParentInfo().getId()) {
                            Intent intent = new Intent(ReaderActivity.this, TopicDetailActivity.class);
                            intent.putExtra(TopicDetailActivity.EXTRA_TOPIC_ID, topic.getId());
                            startActivity(intent);
                            finish();
                            return;
                        }

                        chapterTitle = topic.getTitle();
                        currentPostId = topic.getPostId();
                        topToolbar.setTitle(chapterTitle);
                        tvChapterTitle.setText(chapterTitle);

                        String content = topic.getContent();
                        if (content != null) {
                             fullChapterContent = Html.fromHtml(content, Html.FROM_HTML_MODE_COMPACT).toString();
                             parseContent(content);
                        } else {
                             fullChapterContent = "无内容";
                             parsedSegments.clear();
                             parsedSegments.add(new ContentSegment(ReaderPage.TYPE_TEXT, "无内容"));
                        }

                        // Cache the chapter
                        CacheManager.getInstance(ReaderActivity.this).cacheChapter(
                                topicId, rootTopicId, topic.getPostId(),
                                topic.getTitle(), topic.getContent(), null);
                    }

                    if (data.getMenu() != null) {
                        chapterList = data.getMenu();
                        filteredChapterList.clear();
                        for (int i = 1; i < chapterList.size(); i++) {
                            filteredChapterList.add(chapterList.get(i));
                        }
                        if (chapterListAdapter != null) {
                            chapterListAdapter.updateData(filteredChapterList);
                        }
                        // Cache the menu
                        CacheManager.getInstance(ReaderActivity.this)
                                .cacheChapterMenu(rootTopicId, data.getMenu());
                    }

                    currentTopicId = topicId;

                    prepareVerticalContent();
                    calculatePages();
                    positionReader(topicId, scrollToEnd);

                    preloadNextChapter();
                } else {
                    Toast.makeText(ReaderActivity.this, "加载失败: " + response.message(), Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onFailure(Call<TopicDetailResponse> call, Throwable t) {
                isLoadingChapter = false;
                Toast.makeText(ReaderActivity.this, "网络错误: " + t.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void preloadNextChapter() {
        int nextId = getNextChapterId();
        if (nextId == -1) return;

        CacheManager cache = CacheManager.getInstance(this);
        cache.getChapter(nextId, cached -> {
            if (cached != null) return; // already cached

            String apiKey = UserPreferences.getApiKey(this);
            String apiPass = UserPreferences.getApiPass(this);

            RetrofitClient.getInstance().getTopicDetail(nextId, apiKey, apiPass, "md")
                    .enqueue(new Callback<TopicDetailResponse>() {
                        @Override
                        public void onResponse(Call<TopicDetailResponse> call, Response<TopicDetailResponse> response) {
                            if (response.isSuccessful() && response.body() != null
                                    && response.body().getStatus() == 1) {
                                TopicDetailResponse data = response.body();
                                TopicInfo topic = data.getTopicInfo();
                                if (topic != null && topic.getContent() != null) {
                                    int preloadRootId = (data.getParentInfo() != null)
                                            ? data.getParentInfo().getId() : rootTopicId;
                                    cache.cacheChapter(nextId, preloadRootId,
                                            topic.getPostId(), topic.getTitle(),
                                            topic.getContent(), null);
                                }
                            }
                        }

                        @Override
                        public void onFailure(Call<TopicDetailResponse> call, Throwable t) {
                            // Silent failure — preloading is best-effort
                        }
                    });
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveReadingProgress();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        progressSaveHandler.removeCallbacks(progressSaveRunnable);
        unregisterReceiver(batteryReceiver);
    }

    private void checkAndShowGuide() {
        boolean hasShownGuide = prefs.getBoolean("has_shown_reader_guide", false);
        if (!hasShownGuide) {
            guideOverlay.setAlpha(1f);
            guideOverlay.setVisibility(View.VISIBLE);
            guideOverlay.setOnClickListener(v -> {
                guideOverlay.animate()
                        .alpha(0f)
                        .setDuration(500)
                        .withEndAction(() -> guideOverlay.setVisibility(View.GONE))
                        .start();
                prefs.edit().putBoolean("has_shown_reader_guide", true).apply();
            });
        }
    }
    
    private void setupChapterList() {
        rvChapterList.setLayoutManager(new LinearLayoutManager(this));
        chapterListAdapter = new ChapterListAdapter(false);
        rvChapterList.setAdapter(chapterListAdapter);
    }

    private void jumpToChapter(int chapterId) {
        jumpToChapter(chapterId, false);
    }
    
    private void jumpToChapter(int chapterId, boolean scrollToEnd) {
        fetchChapterContent(chapterId, scrollToEnd);
        hideMenu();
    }

    private void updateCurrentChapterFromPage(int pageIndex) {
        if (pageIndex < 0 || pageIndex >= pages.size()) return;
        
        ReaderPage page = pages.get(pageIndex);
        if (page.type == ReaderPage.TYPE_PREV_CHAPTER_TRIGGER || page.type == ReaderPage.TYPE_NEXT_CHAPTER_TRIGGER) {
            updateHeader(chapterTitle, "");
            return;
        }

        int startOffset = 0;
        int endOffset = 0;
        
        if (!pages.isEmpty() && pages.get(0).type == ReaderPage.TYPE_PREV_CHAPTER_TRIGGER) {
            startOffset = 1;
        }
        
        if (!pages.isEmpty() && pages.get(pages.size() - 1).type == ReaderPage.TYPE_NEXT_CHAPTER_TRIGGER) {
            endOffset = 1;
        }
        
        int realTotal = pages.size() - startOffset - endOffset;
        int realIndex = pageIndex - startOffset + 1;
        
        if (realIndex < 1) realIndex = 1;
        if (realIndex > realTotal) realIndex = realTotal;
        
        if (realTotal > 1) {
            currentProgress = (double) (realIndex - 1) / (realTotal - 1);
        } else if (realTotal == 1) {
            currentProgress = 1.0;
        } else {
            currentProgress = 0d;
        }

        updateHeader(chapterTitle, realIndex + "/" + realTotal);
    }

    private void updateVerticalReadingProgress(double progress01) {
        currentProgress = clamp01(progress01);
        float percent = (float) (currentProgress * 100d);
        updateHeader(chapterTitle, String.format("%.1f%%", percent));
        if (scrollProgressBar != null) {
            scrollProgressBar.setProgress((int) Math.round(percent * 10f));
        }
    }
    
    private void updateHeader(String title, String progressText) {
        tvChapterTitle.setText(title);
        tvChapterProgress.setText(progressText);
    }

    private void saveReadingProgress() {
        if (currentPostId == -1) return;

        String apiKey = UserPreferences.getApiKey(this);
        String apiPass = UserPreferences.getApiPass(this);
        if (apiKey.isEmpty() || apiPass.isEmpty()) return;

        String progressStr = String.format("%.3f", currentProgress);

        RetrofitClient.getInstance().saveReadingProgress(currentPostId, progressStr, apiKey, apiPass).enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                // 不做处理
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                // 不做处理
            }
        });
    }

    private void updateFontSize(float size) {
        refreshReaderContentKeepingProgress();
    }

    private void refreshReaderContentKeepingProgress() {
        double progressToRestore = currentProgress;
        calculatePages();

        if (recyclerView.getVisibility() == View.VISIBLE) {
            prepareVerticalContent();
            recyclerAdapter.updateData(verticalPages);
            scrollVerticalToProgress(progressToRestore);
        } else {
            adapter.updateData(pages);
            int targetPage = computeTargetPagedIndex(progressToRestore);
            viewPager.setCurrentItem(targetPage, false);
            updateCurrentChapterFromPage(targetPage);
        }
    }

    private void addVerticalPage(int type, String content, int chapterId, boolean countsTowardVerticalProgress) {
        ReaderPage page = new ReaderPage(type, content, chapterId, countsTowardVerticalProgress);
        verticalPages.add(page);
        int position = verticalPages.size() - 1;
        verticalEstimatedHeights.put(position, estimateVerticalItemHeight(page));
    }

    private boolean isVerticalProgressablePosition(int position) {
        return position >= 0
                && position < verticalPages.size()
                && verticalPages.get(position).countsTowardVerticalProgress;
    }

    private int estimateVerticalItemHeight(ReaderPage page) {
        switch (page.type) {
            case ReaderPage.TYPE_TEXT:
                return estimateVerticalTextHeight(page.content);
            case ReaderPage.TYPE_IMAGE:
                return estimateVerticalImageHeight();
            case ReaderPage.TYPE_COMMENT:
                return dpToPx(360);
            case ReaderPage.TYPE_LOADING:
            case ReaderPage.TYPE_NEXT_CHAPTER_TRIGGER:
            case ReaderPage.TYPE_PREV_CHAPTER_TRIGGER:
                return dpToPx(60);
            default:
                return dpToPx(80);
        }
    }

    private int estimateVerticalTextHeight(String content) {
        int contentWidth = getVerticalTextContentWidth();
        if (contentWidth <= 0) {
            return dpToPx(120);
        }

        TextPaint paint = new TextPaint();
        paint.setTextSize(currentFontSize * getResources().getDisplayMetrics().scaledDensity);
        paint.setAntiAlias(true);

        String safeContent = content != null ? content : "";
        StaticLayout layout = StaticLayout.Builder.obtain(safeContent, 0, safeContent.length(), paint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, UserPreferences.getLineSpacing(this))
                .setIncludePad(false)
                .build();

        int bottomPadding = (int) (16 * UserPreferences.getLineSpacing(this) * getResources().getDisplayMetrics().density);
        return Math.max(1, layout.getHeight() + bottomPadding);
    }

    private int estimateVerticalImageHeight() {
        int imageWidth = getVerticalImageContentWidth();
        if (imageWidth <= 0) {
            imageWidth = getResources().getDisplayMetrics().widthPixels - dpToPx(32);
        }
        return Math.max(dpToPx(180), (int) (imageWidth * 0.75f) + dpToPx(32));
    }

    private int getVerticalTextContentWidth() {
        int recyclerWidth = recyclerView.getWidth();
        if (recyclerWidth <= 0) {
            recyclerWidth = getResources().getDisplayMetrics().widthPixels;
        }
        int width = recyclerWidth - recyclerView.getPaddingLeft() - recyclerView.getPaddingRight() - dpToPx(48);
        return Math.max(1, width);
    }

    private int getVerticalImageContentWidth() {
        int recyclerWidth = recyclerView.getWidth();
        if (recyclerWidth <= 0) {
            recyclerWidth = getResources().getDisplayMetrics().widthPixels;
        }
        int width = recyclerWidth - recyclerView.getPaddingLeft() - recyclerView.getPaddingRight() - dpToPx(32);
        return Math.max(1, width);
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density);
    }

    private int getVerticalProgressEdgeTolerancePx() {
        return dpToPx(8);
    }

    private int getVerticalViewportTop() {
        return recyclerView.getPaddingTop();
    }

    private int getVerticalViewportBottom() {
        int viewportBottom = recyclerView.getHeight() - recyclerView.getPaddingBottom();
        return Math.max(getVerticalViewportTop(), viewportBottom);
    }

    private int findFirstProgressableVerticalPosition() {
        for (int i = 0; i < verticalPages.size(); i++) {
            if (isVerticalProgressablePosition(i)) {
                return i;
            }
        }
        return 0;
    }

    private int findLastProgressableVerticalPosition() {
        for (int i = verticalPages.size() - 1; i >= 0; i--) {
            if (isVerticalProgressablePosition(i)) {
                return i;
            }
        }
        return Math.max(0, verticalPages.size() - 1);
    }

    private long getTotalVerticalProgressUnits() {
        long totalUnits = 0L;
        for (int i = 0; i < verticalPages.size(); i++) {
            if (isVerticalProgressablePosition(i)) {
                totalUnits += verticalPages.get(i).verticalProgressUnits;
            }
        }
        return totalUnits;
    }

    private long getVerticalProgressUnitsBeforePosition(int position) {
        long totalUnits = 0L;
        for (int i = 0; i < position; i++) {
            if (isVerticalProgressablePosition(i)) {
                totalUnits += verticalPages.get(i).verticalProgressUnits;
            }
        }
        return totalUnits;
    }

    private double getMaxReachableVerticalProgressUnits() {
        long totalProgressUnits = getTotalVerticalProgressUnits();
        if (totalProgressUnits <= 0L) return 0d;

        long totalContentHeight = getVerticalContentHeight();
        int viewportHeight = getVerticalViewportHeight();
        if (totalContentHeight <= viewportHeight) {
            return totalProgressUnits;
        }

        long targetPhysicalOffset = totalContentHeight - viewportHeight;
        long accumulatedUnits = 0L;

        for (int i = 0; i < verticalPages.size(); i++) {
            if (!isVerticalProgressablePosition(i)) continue;

            int itemHeight = Math.max(1, getResolvedVerticalItemHeight(i));
            ReaderPage page = verticalPages.get(i);
            if (targetPhysicalOffset <= itemHeight) {
                double fractionInsideItem = clamp01(targetPhysicalOffset / (double) itemHeight);
                return accumulatedUnits + fractionInsideItem * page.verticalProgressUnits;
            }

            targetPhysicalOffset -= itemHeight;
            accumulatedUnits += page.verticalProgressUnits;
        }

        return totalProgressUnits;
    }

    private int getResolvedVerticalItemHeight(int position) {
        if (position < 0 || position >= verticalPages.size()) return 0;

        int measured = verticalMeasuredHeights.get(position, -1);
        if (measured > 0) return measured;

        int estimated = verticalEstimatedHeights.get(position, -1);
        if (estimated > 0) return estimated;

        int recalculated = estimateVerticalItemHeight(verticalPages.get(position));
        verticalEstimatedHeights.put(position, recalculated);
        return recalculated;
    }

    private long getVerticalContentHeight() {
        long totalHeight = 0L;
        for (int i = 0; i < verticalPages.size(); i++) {
            if (isVerticalProgressablePosition(i)) {
                totalHeight += getResolvedVerticalItemHeight(i);
            }
        }
        return totalHeight;
    }

    private long getVerticalOffsetBeforePosition(int position) {
        long offset = 0L;
        for (int i = 0; i < position; i++) {
            if (isVerticalProgressablePosition(i)) {
                offset += getResolvedVerticalItemHeight(i);
            }
        }
        return offset;
    }

    private int getVerticalViewportHeight() {
        return Math.max(0, getVerticalViewportBottom() - getVerticalViewportTop());
    }

    private void recordMeasuredVerticalItemHeight(int position, int height) {
        if (!isVerticalProgressablePosition(position) || height <= 0) return;

        int previousHeight = verticalMeasuredHeights.get(position, -1);
        if (previousHeight == height) return;

        verticalMeasuredHeights.put(position, height);

        if (recyclerView.getVisibility() == View.VISIBLE) {
            recyclerView.post(() -> {
                RecyclerView.LayoutManager layoutManager = recyclerView.getLayoutManager();
                if (layoutManager instanceof LinearLayoutManager) {
                    updateVerticalReadingProgress(calculateVerticalReadingProgress((LinearLayoutManager) layoutManager));
                }
            });
        }
    }

    private double calculateVerticalReadingProgress(@NonNull LinearLayoutManager layoutManager) {
        if (verticalPages.isEmpty()) return 0d;

        long totalProgressUnits = getTotalVerticalProgressUnits();
        if (totalProgressUnits <= 0L) return 0d;
        double maxReachableProgressUnits = getMaxReachableVerticalProgressUnits();
        if (maxReachableProgressUnits <= 0d) return 0d;

        int firstPos = layoutManager.findFirstVisibleItemPosition();
        int lastPos = layoutManager.findLastVisibleItemPosition();
        if (firstPos == RecyclerView.NO_POSITION || lastPos == RecyclerView.NO_POSITION) {
            return currentProgress;
        }

        int viewportTop = getVerticalViewportTop();
        int edgeTolerancePx = getVerticalProgressEdgeTolerancePx();
        int firstProgressablePosition = findFirstProgressableVerticalPosition();

        View firstProgressableView = layoutManager.findViewByPosition(firstProgressablePosition);
        if (firstProgressableView != null && firstProgressableView.getTop() >= viewportTop - edgeTolerancePx) {
            return 0d;
        }

        for (int position = firstPos; position <= lastPos; position++) {
            if (!isVerticalProgressablePosition(position)) continue;

            View child = layoutManager.findViewByPosition(position);
            if (child == null) continue;
            if (child.getBottom() <= viewportTop) continue;

            ReaderPage page = verticalPages.get(position);
            double fractionInsideItem = clamp01((viewportTop - child.getTop()) / (double) Math.max(1, child.getHeight()));
            long unitsBefore = getVerticalProgressUnitsBeforePosition(position);
            double currentUnits = unitsBefore + fractionInsideItem * page.verticalProgressUnits;
            if (currentUnits <= page.verticalProgressUnits * (edgeTolerancePx / (double) Math.max(1, child.getHeight()))) {
                return 0d;
            }
            if (maxReachableProgressUnits - currentUnits <= page.verticalProgressUnits * (edgeTolerancePx / (double) Math.max(1, child.getHeight()))) {
                return 1d;
            }
            return clamp01(currentUnits / maxReachableProgressUnits);
        }

        if (firstPos <= firstProgressablePosition) {
            return 0d;
        }
        return currentProgress;
    }

    private int findVerticalPositionForProgress(double progress01) {
        if (verticalPages.isEmpty()) return 0;

        double maxReachableProgressUnits = getMaxReachableVerticalProgressUnits();
        if (maxReachableProgressUnits <= 0d) return findFirstProgressableVerticalPosition();
        double clampedProgress = clamp01(progress01);
        double targetProgressUnits = clampedProgress * maxReachableProgressUnits;

        long accumulatedUnits = 0L;
        int lastProgressPosition = findLastProgressableVerticalPosition();
        for (int i = 0; i < verticalPages.size(); i++) {
            if (!isVerticalProgressablePosition(i)) continue;

            long itemUnits = verticalPages.get(i).verticalProgressUnits;
            if (targetProgressUnits < accumulatedUnits + itemUnits || i == lastProgressPosition) {
                return i;
            }
            accumulatedUnits += itemUnits;
        }

        return lastProgressPosition;
    }

    private void scrollVerticalToProgress(double progress01) {
        if (verticalPages.isEmpty()) {
            updateVerticalReadingProgress(progress01);
            return;
        }

        double clampedProgress = clamp01(progress01);
        double maxReachableProgressUnits = getMaxReachableVerticalProgressUnits();
        if (maxReachableProgressUnits <= 0d) {
            updateVerticalReadingProgress(clampedProgress);
            return;
        }

        int targetPosition = findVerticalPositionForProgress(clampedProgress);
        long progressUnitsBefore = getVerticalProgressUnitsBeforePosition(targetPosition);
        ReaderPage targetPage = verticalPages.get(targetPosition);
        double targetProgressUnits = clampedProgress * maxReachableProgressUnits;
        double fractionInsideItem = targetPage.verticalProgressUnits > 0L
                ? (targetProgressUnits - progressUnitsBefore) / (double) targetPage.verticalProgressUnits
                : 0d;
        int offsetInsideItem = (int) Math.round(clamp01(fractionInsideItem) * getResolvedVerticalItemHeight(targetPosition));

        recyclerView.post(() -> {
            RecyclerView.LayoutManager baseLayoutManager = recyclerView.getLayoutManager();
            if (!(baseLayoutManager instanceof LinearLayoutManager)) {
                recyclerView.scrollToPosition(targetPosition);
                updateVerticalReadingProgress(clampedProgress);
                return;
            }

            LinearLayoutManager layoutManager = (LinearLayoutManager) baseLayoutManager;
            layoutManager.scrollToPositionWithOffset(targetPosition, getVerticalViewportTop() - offsetInsideItem);
            recyclerView.post(() -> updateVerticalReadingProgress(calculateVerticalReadingProgress(layoutManager)));
        });
    }

    private void saveFontSize() {
        prefs.edit().putFloat("reader_font_size", currentFontSize).apply();
    }

    private void parseContent(String content) {
        parsedSegments.clear();
        Pattern imgPattern = Pattern.compile("<img[^>]+src\\s*=\\s*['\"]([^'\"]+)['\"][^>]*>|!\\[.*?\\]\\((.*?)\\)");
        Matcher matcher = imgPattern.matcher(content);
        int lastEnd = 0;
        
        while (matcher.find()) {
            String textPart = content.substring(lastEnd, matcher.start());
            if (!textPart.trim().isEmpty()) {
                parsedSegments.add(new ContentSegment(ReaderPage.TYPE_TEXT, textPart));
            }
            
            String imgSrc = matcher.group(1);
            if (imgSrc == null) {
                imgSrc = matcher.group(2);
            }
            
            if (imgSrc != null && !imgSrc.isEmpty()) {
                parsedSegments.add(new ContentSegment(ReaderPage.TYPE_IMAGE, imgSrc));
            }
            
            lastEnd = matcher.end();
        }
        
        String tail = content.substring(lastEnd);
        if (!tail.trim().isEmpty()) {
            parsedSegments.add(new ContentSegment(ReaderPage.TYPE_TEXT, tail));
        }
        
        if (parsedSegments.isEmpty() && !content.isEmpty()) {
            String finalContent = content;
            parsedSegments.add(new ContentSegment(ReaderPage.TYPE_TEXT, finalContent));
        }
    }

    private void prepareVerticalContent() {
        verticalPages.clear();
        paragraphStartOffsets.clear();
        chapterVerticalIndices.clear();
        verticalEstimatedHeights.clear();
        verticalMeasuredHeights.clear();
        
        if (fullChapterContent.equals("加载中...")) {
            addVerticalPage(ReaderPage.TYPE_LOADING, null, currentTopicId, false);
            if (recyclerAdapter != null) {
                recyclerAdapter.notifyDataSetChanged();
            }
            return;
        }

        if (getPrevChapterId() != -1) {
            addVerticalPage(ReaderPage.TYPE_PREV_CHAPTER_TRIGGER, null, -1, false);
        }

        chapterVerticalIndices.add(verticalPages.size());
        String paragraphSpacing = "\n";

        String titleContent = chapterTitle + paragraphSpacing;
        addVerticalPage(ReaderPage.TYPE_TEXT, titleContent, currentTopicId, false);
        paragraphStartOffsets.add(0);

        for (ContentSegment segment : parsedSegments) {
            if (segment.type == ReaderPage.TYPE_TEXT) {
                String[] paragraphs = segment.content.split("\n");
                for (String paragraph : paragraphs) {
                    if (!paragraph.trim().isEmpty()) {
                        String paragraphText = "\u3000\u3000" + paragraph.trim();
                        addVerticalPage(ReaderPage.TYPE_TEXT, paragraphText, currentTopicId, true);
                        paragraphStartOffsets.add(0);
                    }
                }
            } else if (segment.type == ReaderPage.TYPE_IMAGE) {
                addVerticalPage(ReaderPage.TYPE_IMAGE, segment.content, currentTopicId, true);
                paragraphStartOffsets.add(0);
            }
        }
        
        addVerticalPage(ReaderPage.TYPE_COMMENT, null, currentTopicId, false);
        paragraphStartOffsets.add(0);
        
        if (getNextChapterId() != -1) {
            addVerticalPage(ReaderPage.TYPE_NEXT_CHAPTER_TRIGGER, null, -1, false);
        }
        
        if (recyclerAdapter != null) {
            recyclerAdapter.notifyDataSetChanged();
        }
    }

    private void updatePageMode(boolean isVertical) {
        if (isVertical) {
            viewPager.setVisibility(View.GONE);
            recyclerView.setVisibility(View.VISIBLE);
            if (scrollProgressBar != null) {
                if (UserPreferences.isShowReaderProgress(this)) {
                    scrollProgressBar.setVisibility(View.VISIBLE);
                } else {
                    scrollProgressBar.setVisibility(View.GONE);
                }
            }
            
            applyReaderTheme(UserPreferences.getReaderTheme(this));
            
            prepareVerticalContent();
            recyclerAdapter.updateData(verticalPages);
            scrollVerticalToProgress(currentProgress);

        } else {
            recyclerView.setVisibility(View.GONE);
            viewPager.setVisibility(View.VISIBLE);
            if (scrollProgressBar != null) {
                scrollProgressBar.setVisibility(View.GONE);
            }
            
            applyReaderTheme(UserPreferences.getReaderTheme(this));
            
            calculatePages();
            adapter.updateData(pages);

            int targetPage = computeTargetPagedIndex(currentProgress);
            viewPager.setCurrentItem(targetPage, false);
            updateCurrentChapterFromPage(targetPage);
        }
    }
    
    private void applyReaderTheme(int theme) {
        int bgColor;
        int textColor;
        boolean isDark;
        
        switch (theme) {
            case 1: // 纸黄
                bgColor = Color.parseColor("#E4E2CC");
                textColor = Color.BLACK;
                isDark = false;
                break;
            case 2: // 抹茶
                bgColor = Color.parseColor("#E1EED5");
                textColor = Color.BLACK;
                isDark = false;
                break;
            case 3: // 海蓝
                bgColor = Color.parseColor("#D5E3EF");
                textColor = Color.BLACK;
                isDark = false;
                break;
            default: // 默认
                bgColor = getThemeColor(android.R.attr.colorBackground);
                textColor = getThemeColor(com.google.android.material.R.attr.colorOnBackground);
                int nightModeFlags = getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
                isDark = (nightModeFlags == android.content.res.Configuration.UI_MODE_NIGHT_YES);
                break;
        }

        findViewById(android.R.id.content).setBackgroundColor(bgColor);
        viewPager.setBackgroundColor(bgColor);
        recyclerView.setBackgroundColor(bgColor);
        
        boolean isVertical = recyclerView.getVisibility() == View.VISIBLE;
        if (theme != 0 || isVertical) {
            readerHeader.setBackgroundColor(bgColor);
            readerFooter.setBackgroundColor(bgColor);
        } else {
            readerHeader.setBackground(null);
            readerFooter.setBackground(null);
        }

        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (controller != null) {
            boolean useLightBar = !isDark;
            if (theme >= 1 && theme <= 3) useLightBar = true;
            
            controller.setAppearanceLightStatusBars(useLightBar);
            controller.setAppearanceLightNavigationBars(useLightBar);
        }

        if (tvChapterTitle != null) tvChapterTitle.setTextColor(textColor);
        if (tvChapterProgress != null) tvChapterProgress.setTextColor(textColor);
        if (tvBatteryLevel != null) tvBatteryLevel.setTextColor(textColor);
        if (tcSystemTime != null) tcSystemTime.setTextColor(textColor);
        
        if (ivCharging != null) {
            ivCharging.setColorFilter(textColor);
        }
        if (ivBatteryFrame != null) {
            ivBatteryFrame.setColorFilter(textColor);
        }
        if (viewBatteryLevel != null) {
            viewBatteryLevel.setBackgroundTintList(android.content.res.ColorStateList.valueOf(textColor));
        }
        
        if (adapter != null) adapter.notifyDataSetChanged();
        if (recyclerAdapter != null) recyclerAdapter.notifyDataSetChanged();
    }

    private int getThemeColor(int attr) {
        TypedValue typedValue = new TypedValue();
        getTheme().resolveAttribute(attr, typedValue, true);
        return typedValue.data;
    }

    private void calculatePages() {
        int width = viewPager.getWidth();
        int height = viewPager.getHeight();

        if (fullChapterContent.equals("加载中...")) {
            pages.clear();
            pages.add(new ReaderPage(ReaderPage.TYPE_LOADING, null, currentTopicId));
            if (adapter != null) {
                adapter.notifyDataSetChanged();
            }
            return;
        }

        if (width > 0 && height > 0) {
            lastWidth = width;
            lastHeight = height;
        } else if (lastWidth > 0 && lastHeight > 0) {
            width = lastWidth;
            height = lastHeight;
        } else {
            width = getResources().getDisplayMetrics().widthPixels;
            height = getResources().getDisplayMetrics().heightPixels;
            lastWidth = width;
            lastHeight = height;
        }
        
        int padding = (int) (24 * getResources().getDisplayMetrics().density);
        int contentWidth = width - padding * 2;
        int contentHeight = height - viewPager.getPaddingTop() - viewPager.getPaddingBottom() - padding * 2;

        if (contentWidth <= 0 || contentHeight <= 0) return;

        TextPaint paint = new TextPaint();
        paint.setTextSize(currentFontSize * getResources().getDisplayMetrics().scaledDensity);
        paint.setAntiAlias(true);
        paint.setColor(getResources().getColor(android.R.color.primary_text_dark, getTheme()));

        pages.clear();
        chapterStartPageIndices.clear();
        pageStartOffsets.clear();

        if (getPrevChapterId() != -1) {
            pages.add(new ReaderPage(ReaderPage.TYPE_PREV_CHAPTER_TRIGGER, null, -1));
            pageStartOffsets.add(0);
        }
        
        int globalOffset = 0;

        chapterStartPageIndices.add(pages.size());
        
        List<ContentSegment> allSegments = new ArrayList<>();
        if (!parsedSegments.isEmpty() && parsedSegments.get(0).type == ReaderPage.TYPE_TEXT) {
             String combinedContent = chapterTitle + "\n\n" + parsedSegments.get(0).content;
             allSegments.add(new ContentSegment(ReaderPage.TYPE_TEXT, combinedContent));
             allSegments.addAll(parsedSegments.subList(1, parsedSegments.size()));
        } else {
             allSegments.add(new ContentSegment(ReaderPage.TYPE_TEXT, chapterTitle + "\n\n"));
             allSegments.addAll(parsedSegments);
        }

        float lineSpacingMultiplier = UserPreferences.getLineSpacing(this);

        for (ContentSegment segment : allSegments) {
            if (segment.type == ReaderPage.TYPE_TEXT) {
                String formattedContent = segment.content.replaceAll("(?m)^(?=.)", "\u3000\u3000");
                
                StaticLayout layout = StaticLayout.Builder.obtain(formattedContent, 0, formattedContent.length(), paint, contentWidth)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(0f, lineSpacingMultiplier)
                        .setIncludePad(false)
                        .build();

                int startLine = 0;
                while (startLine < layout.getLineCount()) {
                    int lineTop = layout.getLineTop(startLine);
                    int endLine = layout.getLineForVertical(lineTop + contentHeight);
                    
                    if (layout.getLineBottom(endLine) > lineTop + contentHeight) {
                        endLine--;
                    }
                    
                    if (endLine < startLine) endLine = startLine;
                    
                    int startOffset = layout.getLineStart(startLine);
                    int endOffset = layout.getLineEnd(endLine);
                    
                    if (endOffset > startOffset) {
                        String pageContent = formattedContent.substring(startOffset, endOffset);
                        boolean isLastPage = (endLine >= layout.getLineCount() - 1);
                        
                        if (!isLastPage || !pageContent.trim().isEmpty()) {
                            pages.add(new ReaderPage(ReaderPage.TYPE_TEXT, pageContent, currentTopicId));
                            pageStartOffsets.add(globalOffset + startOffset);
                        }
                    }
                    
                    startLine = endLine + 1;
                }
                globalOffset += formattedContent.length();
            } else if (segment.type == ReaderPage.TYPE_IMAGE) {
                pages.add(new ReaderPage(ReaderPage.TYPE_IMAGE, segment.content, currentTopicId));
                pageStartOffsets.add(globalOffset);
                globalOffset += 1;
            }
        }
        
        pages.add(new ReaderPage(ReaderPage.TYPE_COMMENT, null, currentTopicId));
        pageStartOffsets.add(globalOffset);
        
        if (getNextChapterId() != -1) {
            pages.add(new ReaderPage(ReaderPage.TYPE_NEXT_CHAPTER_TRIGGER, null, -1));
            pageStartOffsets.add(globalOffset);
        }
        
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
    }

    private void toggleMenu() {
        if (isMenuVisible) {
            hideMenu();
        } else {
            showMenu();
        }
    }

    private void animateButtonColor(TextView tv, int fromColor, int toColor) {
        ValueAnimator colorAnimation = ValueAnimator.ofObject(new ArgbEvaluator(), fromColor, toColor);
        colorAnimation.setDuration(250);
        colorAnimation.addUpdateListener(animator -> {
            int color = (int) animator.getAnimatedValue();
            tv.setTextColor(color);
            tv.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(color));
        });
        colorAnimation.start();
    }

    private void updateBottomMenuButtons() {
        int primaryColor = getThemeColor(com.google.android.material.R.attr.colorPrimary);
        int normalColor = getThemeColor(com.google.android.material.R.attr.colorOnSurfaceVariant);

        if (btnChapterList instanceof TextView) {
            TextView tv = (TextView) btnChapterList;
            int targetColor = (chapterListPanel.getVisibility() == View.VISIBLE) ? primaryColor : normalColor;
            int currentColor = tv.getCurrentTextColor();
            if (currentColor != targetColor) {
                animateButtonColor(tv, currentColor, targetColor);
            }
        }

        if (btnSettings instanceof TextView) {
            TextView tv = (TextView) btnSettings;
            int targetColor = (settingsPanel.getVisibility() == View.VISIBLE) ? primaryColor : normalColor;
            int currentColor = tv.getCurrentTextColor();
            if (currentColor != targetColor) {
                animateButtonColor(tv, currentColor, targetColor);
            }
        }
    }

    private void toggleSettingsPanel() {
        if (chapterListPanel.getVisibility() == View.VISIBLE) {
            chapterListPanel.setVisibility(View.GONE);
        }

        if (settingsPanel.getVisibility() == View.VISIBLE) {
            TransitionManager.beginDelayedTransition(bottomSheetContainer);
            settingsPanel.setVisibility(View.GONE);
        } else {
            TransitionManager.beginDelayedTransition(bottomSheetContainer);
            settingsPanel.setVisibility(View.VISIBLE);
        }
        updateBottomMenuButtons();
    }

    private void toggleChapterList() {
        if (settingsPanel.getVisibility() == View.VISIBLE) {
            settingsPanel.setVisibility(View.GONE);
        }

        if (chapterListPanel.getVisibility() == View.VISIBLE) {
            TransitionManager.beginDelayedTransition(bottomSheetContainer);
            chapterListPanel.setVisibility(View.GONE);
        } else {
            TransitionManager.beginDelayedTransition(bottomSheetContainer);
            chapterListPanel.setVisibility(View.VISIBLE);
            if (!filteredChapterList.isEmpty()) {
                int currentIndex = -1;
                for (int i = 0; i < filteredChapterList.size(); i++) {
                    if (filteredChapterList.get(i).getId() == currentTopicId) {
                        currentIndex = i;
                        break;
                    }
                }
                if (currentIndex != -1) {
                    int finalIndex = currentIndex;
                    rvChapterList.post(() -> {
                        LinearLayoutManager layoutManager = (LinearLayoutManager) rvChapterList.getLayoutManager();
                        if (layoutManager != null) {
                            layoutManager.scrollToPositionWithOffset(finalIndex, 0);
                        }
                    });
                }
            }
        }
        updateBottomMenuButtons();
    }

    private void showMenu() {
        menuOverlay.setVisibility(View.VISIBLE);
        dimLayer.setClickable(true);
        dimLayer.animate().alpha(1f).setDuration(300).start();
        
        showSystemUI();
        
        topToolbar.animate().translationY(0).setDuration(300).start();
        bottomSheetContainer.animate().translationY(0).setDuration(300).start();
        
        isMenuVisible = true;
    }

    private void hideMenu() {
        dimLayer.setClickable(false);
        dimLayer.animate().alpha(0f).setDuration(300).start();
        
        topToolbar.animate().translationY(-topToolbar.getBottom()).setDuration(300).start();
        
        bottomSheetContainer.animate().translationY(menuOverlay.getHeight() - bottomSheetContainer.getTop()).setDuration(300)
                .withEndAction(() -> {
                    settingsPanel.setVisibility(View.GONE);
                    chapterListPanel.setVisibility(View.GONE);
                    updateBottomMenuButtons();
                    hideSystemUI();
                }).start();
        
        isMenuVisible = false;
    }

    private void hideSystemUI() {
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.hide(WindowInsetsCompat.Type.systemBars());
        controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }

    private void showSystemUI() {
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.show(WindowInsetsCompat.Type.systemBars());
        controller.setAppearanceLightStatusBars(false);
    }

    private class ReaderAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private List<ReaderPage> data;
        private boolean isVerticalMode;

        ReaderAdapter(List<ReaderPage> data, boolean isVerticalMode) {
            this.data = data;
            this.isVerticalMode = isVerticalMode;
        }
        
        @Override
        public int getItemViewType(int position) {
            return data.get(position).type;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == ReaderPage.TYPE_LOADING || viewType == ReaderPage.TYPE_NEXT_CHAPTER_TRIGGER || viewType == ReaderPage.TYPE_PREV_CHAPTER_TRIGGER) {
                View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_reader_loading, parent, false);
                RecyclerView.ViewHolder holder = new LoadingViewHolder(view);
                attachVerticalHeightTracker(holder);
                return holder;
            } else if (viewType == ReaderPage.TYPE_COMMENT) {
                View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_reader_comment_page, parent, false);
                
                if (isVerticalMode) {
                    ViewGroup.LayoutParams params = view.getLayoutParams();
                    params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    view.setLayoutParams(params);
                    
                    RecyclerView rv = view.findViewById(R.id.rvRecommendedTopics);
                    LinearLayout.LayoutParams rvParams = (LinearLayout.LayoutParams) rv.getLayoutParams();
                    rvParams.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    rvParams.weight = 0;
                    rv.setLayoutParams(rvParams);
                }
                
                RecyclerView.ViewHolder holder = new CommentViewHolder(view);
                attachVerticalHeightTracker(holder);
                return holder;
            } else if (viewType == ReaderPage.TYPE_IMAGE) {
                View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_reader_image, parent, false);
                
                if (isVerticalMode) {
                    ViewGroup.LayoutParams params = view.getLayoutParams();
                    params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    view.setLayoutParams(params);
                } else {
                    ViewGroup.LayoutParams params = view.getLayoutParams();
                    params.height = ViewGroup.LayoutParams.MATCH_PARENT;
                    view.setLayoutParams(params);
                }
                
                RecyclerView.ViewHolder holder = new ImageViewHolder(view);
                attachVerticalHeightTracker(holder);
                return holder;
            } else {
                View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_reader_page, parent, false);
                
                if (isVerticalMode) {
                    ViewGroup.LayoutParams params = view.getLayoutParams();
                    params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    view.setLayoutParams(params);
                    
                    TextView textView = view.findViewById(R.id.pageContentTextView);
                    ViewGroup.LayoutParams textParams = textView.getLayoutParams();
                    textParams.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    textView.setLayoutParams(textParams);
                    
                    int horizontalPadding = (int) (24 * parent.getContext().getResources().getDisplayMetrics().density);
                    float lineSpacing = UserPreferences.getLineSpacing(parent.getContext());
                    int bottomPadding = (int) (16 * lineSpacing * parent.getContext().getResources().getDisplayMetrics().density);
                    textView.setPadding(horizontalPadding, 0, horizontalPadding, bottomPadding);
                }
                
                RecyclerView.ViewHolder holder = new TextViewHolder(view);
                attachVerticalHeightTracker(holder);
                return holder;
            }
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            ReaderPage page = data.get(position);
            
            View.OnTouchListener touchListener = (v, event) -> {
                if (gestureDetector != null) {
                    return gestureDetector.onTouchEvent(event);
                }
                return false;
            };
            
            if (holder instanceof CommentViewHolder) {
                CommentViewHolder commentHolder = (CommentViewHolder) holder;
                commentHolder.bind(page.chapterId);
            } else if (holder instanceof TextViewHolder) {
                TextViewHolder textHolder = (TextViewHolder) holder;
                textHolder.textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, currentFontSize);
                float lineSpacing = UserPreferences.getLineSpacing(ReaderActivity.this);
                textHolder.textView.setLineSpacing(0, lineSpacing);
                
                int theme = UserPreferences.getReaderTheme(ReaderActivity.this);
                if (theme >= 1 && theme <= 3) {
                    textHolder.textView.setTextColor(Color.BLACK);
                } else {
                    textHolder.textView.setTextColor(getThemeColor(com.google.android.material.R.attr.colorOnBackground));
                }

                int spacingPx = (int) (16 * lineSpacing * holder.itemView.getContext().getResources().getDisplayMetrics().density);
                
                if (isVerticalMode) {
                    int horizontalPadding = (int) (24 * holder.itemView.getContext().getResources().getDisplayMetrics().density);
                    textHolder.textView.setPadding(horizontalPadding, 0, horizontalPadding, spacingPx);
                } else {
                    ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) textHolder.textView.getLayoutParams();
                    lp.bottomMargin = spacingPx;
                    textHolder.textView.setLayoutParams(lp);
                }

                if (markwon != null) {
                    markwon.setMarkdown(textHolder.textView, page.content);
                } else {
                    textHolder.textView.setText(page.content);
                }
                textHolder.textView.setOnTouchListener(touchListener);
                textHolder.itemView.setOnTouchListener(touchListener);
            } else if (holder instanceof ImageViewHolder) {
                ImageViewHolder imageHolder = (ImageViewHolder) holder;
                
                int cornerRadius = (int) (12 * holder.itemView.getContext().getResources().getDisplayMetrics().density);
                
                try {
                    Glide.with(imageHolder.imageView.getContext())
                            .load(page.content)
                            .apply(RequestOptions.bitmapTransform(new RoundedCorners(cornerRadius)))
                            .placeholder(R.drawable.placeholder_image)
                            .error(android.R.drawable.ic_menu_report_image)
                            .into(imageHolder.imageView);
                } catch (Exception e) {
                    e.printStackTrace();
                }

                imageHolder.itemView.setOnTouchListener(touchListener);
            } else if (holder instanceof LoadingViewHolder) {
                LoadingViewHolder loadingHolder = (LoadingViewHolder) holder;

                int theme = UserPreferences.getReaderTheme(ReaderActivity.this);
                int textColor;
                if (theme >= 1 && theme <= 3) {
                    textColor = Color.BLACK;
                } else {
                    textColor = getThemeColor(com.google.android.material.R.attr.colorOnBackground);
                }
                loadingHolder.tvLoading.setTextColor(textColor);
                if (loadingHolder.pbLoading != null) {
                    loadingHolder.pbLoading.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(textColor));
                }
                
                if (page.type == ReaderPage.TYPE_LOADING) {
                    loadingHolder.tvLoading.setText("加载中...");
                    if (loadingHolder.pbLoading != null) loadingHolder.pbLoading.setVisibility(View.VISIBLE);
                    loadingHolder.itemView.setOnClickListener(null);
                } else if (page.type == ReaderPage.TYPE_NEXT_CHAPTER_TRIGGER) {
                    if (loadingHolder.pbLoading != null) loadingHolder.pbLoading.setVisibility(View.GONE);
                    if (isVerticalMode) {
                        loadingHolder.tvLoading.setText("点击跳转下一章");
                        TypedValue typedValue = new TypedValue();
                        holder.itemView.getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, typedValue, true);
                        loadingHolder.itemView.setBackgroundResource(typedValue.resourceId);
                        
                        ViewGroup.LayoutParams params = loadingHolder.itemView.getLayoutParams();
                        if (params != null) {
                            params.height = (int) (60 * holder.itemView.getContext().getResources().getDisplayMetrics().density);
                            loadingHolder.itemView.setLayoutParams(params);
                        }
                        
                        loadingHolder.itemView.setOnClickListener(v -> {
                            if (!isLoadingChapter) {
                                int nextId = getNextChapterId();
                                if (nextId != -1) {
                                    jumpToChapter(nextId);
                                } else {
                                    Toast.makeText(ReaderActivity.this, "没有下一章了", Toast.LENGTH_SHORT).show();
                                }
                            }
                        });
                    } else {
                        loadingHolder.tvLoading.setText("加载中...");
                        loadingHolder.itemView.setOnClickListener(null);
                        loadingHolder.itemView.setBackground(null);
                    }
                } else if (page.type == ReaderPage.TYPE_PREV_CHAPTER_TRIGGER) {
                    if (loadingHolder.pbLoading != null) loadingHolder.pbLoading.setVisibility(View.GONE);
                    if (isVerticalMode) {
                        loadingHolder.tvLoading.setText("点击跳转上一章");
                        TypedValue typedValue = new TypedValue();
                        holder.itemView.getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, typedValue, true);
                        loadingHolder.itemView.setBackgroundResource(typedValue.resourceId);

                        ViewGroup.LayoutParams params = loadingHolder.itemView.getLayoutParams();
                        if (params != null) {
                            params.height = (int) (60 * holder.itemView.getContext().getResources().getDisplayMetrics().density);
                            loadingHolder.itemView.setLayoutParams(params);
                        }

                        loadingHolder.itemView.setOnClickListener(v -> {
                            if (!isLoadingChapter) {
                                int prevId = getPrevChapterId();
                                if (prevId != -1) {
                                    jumpToChapter(prevId, true);
                                } else {
                                    Toast.makeText(ReaderActivity.this, "没有上一章了", Toast.LENGTH_SHORT).show();
                                }
                            }
                        });
                    } else {
                        loadingHolder.tvLoading.setText("加载中...");
                        loadingHolder.itemView.setOnClickListener(null);
                        loadingHolder.itemView.setBackground(null);
                    }
                }
            }

        }

        private void attachVerticalHeightTracker(@NonNull RecyclerView.ViewHolder holder) {
            if (!isVerticalMode) return;

            holder.itemView.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                int position = holder.getBindingAdapterPosition();
                if (position != RecyclerView.NO_POSITION) {
                    recordMeasuredVerticalItemHeight(position, bottom - top);
                }
            });
        }

        @Override
        public int getItemCount() {
            return data.size();
        }
        
        public void updateData(List<ReaderPage> newData) {
            this.data = newData;
            notifyDataSetChanged();
        }

        class TextViewHolder extends RecyclerView.ViewHolder {
            TextView textView;

            TextViewHolder(View itemView) {
                super(itemView);
                textView = itemView.findViewById(R.id.pageContentTextView);
            }
        }

        class ImageViewHolder extends RecyclerView.ViewHolder {
            ImageView imageView;

            ImageViewHolder(View itemView) {
                super(itemView);
                imageView = itemView.findViewById(R.id.ivReaderImage);
            }
        }

        class LoadingViewHolder extends RecyclerView.ViewHolder {
            TextView tvLoading;
            ProgressBar pbLoading;
            LoadingViewHolder(View itemView) {
                super(itemView);
                tvLoading = itemView.findViewById(R.id.tvLoading);
                pbLoading = itemView.findViewById(R.id.pbLoading);
            }
        }
        
        class CommentViewHolder extends RecyclerView.ViewHolder {
            TextView tvChapterTitle;
            RecyclerView rvRecommendedTopics;
            TextView tvContinueRead;
            ChapterListAdapter nextChaptersAdapter;
            
            CommentViewHolder(View itemView) {
                super(itemView);
                tvChapterTitle = itemView.findViewById(R.id.tvChapterTitle);
                rvRecommendedTopics = itemView.findViewById(R.id.rvRecommendedTopics);
                tvContinueRead = itemView.findViewById(R.id.tvContinueRead);
                
                rvRecommendedTopics.setLayoutManager(new LinearLayoutManager(itemView.getContext()) {
                    @Override
                    public boolean canScrollVertically() {
                        return !isVerticalMode;
                    }
                });
                
                nextChaptersAdapter = new ChapterListAdapter(true);
                rvRecommendedTopics.setAdapter(nextChaptersAdapter);
            }
            
            void bind(int chapterId) {
                // 根据模式调整可见性和样式
                int theme = UserPreferences.getReaderTheme(ReaderActivity.this);
                int textColor;
                if (theme >= 1 && theme <= 3) {
                    textColor = Color.BLACK;
                } else {
                    textColor = getThemeColor(com.google.android.material.R.attr.colorOnSurface);
                }

                if (isVerticalMode) {
                    if (tvChapterTitle != null) tvChapterTitle.setVisibility(View.GONE);
                    if (rvRecommendedTopics != null) rvRecommendedTopics.setVisibility(View.GONE);
                } else {
                    if (tvChapterTitle != null) {
                        tvChapterTitle.setVisibility(View.VISIBLE);
                        tvChapterTitle.setText("章节列表");
                        tvChapterTitle.setTextColor(textColor);
                    }
                    if (rvRecommendedTopics != null) rvRecommendedTopics.setVisibility(View.VISIBLE);
                }

                int nextChapterId = getNextChapterId();
                tvContinueRead.setVisibility(View.VISIBLE);
                tvContinueRead.setTextColor(textColor);
                
                if (nextChapterId != -1) {
                    if (isVerticalMode) {
                        tvContinueRead.setVisibility(View.GONE);
                    } else {
                        tvContinueRead.setText("左滑进入下一章");
                        tvContinueRead.setOnClickListener(v -> jumpToChapter(nextChapterId));
                        tvContinueRead.setVisibility(View.VISIBLE);
                    }
                } else {
                    tvContinueRead.setText("当前为最后一章");
                    tvContinueRead.setOnClickListener(null);
                    tvContinueRead.setVisibility(View.VISIBLE);
                }
                
                if (!isVerticalMode) {
                    ViewGroup.LayoutParams params = tvContinueRead.getLayoutParams();
                    if (params != null) {
                        params.width = ViewGroup.LayoutParams.WRAP_CONTENT;
                        tvContinueRead.setLayoutParams(params);
                    }
                    tvContinueRead.setGravity(android.view.Gravity.NO_GRAVITY);
                    tvContinueRead.setPadding(0, 0, 0, 0);
                    tvContinueRead.setTextSize(14);
                }
                
                if (!isVerticalMode) {
                    nextChaptersAdapter.updateData(filteredChapterList);
                    
                    int currentIndex = -1;
                    for (int i = 0; i < filteredChapterList.size(); i++) {
                        if (filteredChapterList.get(i).getId() == currentTopicId) {
                            currentIndex = i;
                            break;
                        }
                    }
                    
                    if (currentIndex != -1) {
                        rvRecommendedTopics.scrollToPosition(currentIndex);
                    }
                }
            }
        }
    }
    
    private static double clamp01(double v) {
        if (v < 0d) return 0d;
        if (v > 1d) return 1d;
        return v;
    }
    
    private boolean shouldApplyInitialProgress(int topicId) {
        return !initialProgressApplied && initialProgress >= 0d && topicId == initialTopicId;
    }
    
    private int computeTargetPagedIndex(double progress01) {
        if (pages == null || pages.isEmpty()) return 0;
        int startOffset = (!pages.isEmpty() && pages.get(0).type == ReaderPage.TYPE_PREV_CHAPTER_TRIGGER) ? 1 : 0;
        int endOffset = (!pages.isEmpty() && pages.get(pages.size() - 1).type == ReaderPage.TYPE_NEXT_CHAPTER_TRIGGER) ? 1 : 0;
        int realTotal = pages.size() - startOffset - endOffset;
        if (realTotal <= 0) return startOffset;
        
        int realIndex = (int) Math.floor(clamp01(progress01) * realTotal);
        if (realIndex >= realTotal) realIndex = realTotal - 1;
        if (realIndex < 0) realIndex = 0;
        return startOffset + realIndex;
    }
    
    private int getNextChapterId() {
        if (filteredChapterList == null || filteredChapterList.isEmpty()) return -1;
        for (int i = 0; i < filteredChapterList.size(); i++) {
            if (filteredChapterList.get(i).getId() == currentTopicId) {
                if (i + 1 < filteredChapterList.size()) {
                    return filteredChapterList.get(i + 1).getId();
                }
                break;
            }
        }
        return -1;
    }
    
    private int getPrevChapterId() {
        if (filteredChapterList == null || filteredChapterList.isEmpty()) return -1;
        for (int i = 0; i < filteredChapterList.size(); i++) {
            if (filteredChapterList.get(i).getId() == currentTopicId) {
                if (i - 1 >= 0) {
                    return filteredChapterList.get(i - 1).getId();
                }
                break;
            }
        }
        return -1;
    }

    private class ChapterListAdapter extends RecyclerView.Adapter<ChapterListAdapter.ViewHolder> {
        private List<ChapterMenuItem> displayList = new ArrayList<>();
        private boolean isReaderContent;

        public ChapterListAdapter() {
            this.isReaderContent = false;
        }

        public ChapterListAdapter(boolean isReaderContent) {
            this.isReaderContent = isReaderContent;
        }

        public void updateData(List<ChapterMenuItem> newData) {
            displayList.clear();
            if (newData != null) {
                displayList.addAll(newData);
            }
            notifyDataSetChanged();
        }
        
        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            TextView view = new TextView(parent.getContext());
            view.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            view.setMinHeight((int) (56 * parent.getContext().getResources().getDisplayMetrics().density));
            view.setGravity(android.view.Gravity.CENTER_VERTICAL);
            
            int paddingHorizontal = (int) (16 * parent.getContext().getResources().getDisplayMetrics().density);
            int paddingVertical = (int) (12 * parent.getContext().getResources().getDisplayMetrics().density);
            view.setPadding(paddingHorizontal, paddingVertical, paddingHorizontal, paddingVertical);
            
            view.setTextSize(16);
            
            TypedValue typedValue = new TypedValue();
            parent.getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, typedValue, true);
            view.setBackgroundResource(typedValue.resourceId);
            
            return new ViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            ChapterMenuItem item = displayList.get(position);
            holder.textView.setText(item.getTitle());
            
            TypedValue typedValue = new TypedValue();
            if (item.getId() == currentTopicId) {
                getTheme().resolveAttribute(com.google.android.material.R.attr.colorPrimary, typedValue, true);
                holder.textView.setTextColor(typedValue.data);
            } else {
                if (isReaderContent) {
                    int theme = UserPreferences.getReaderTheme(ReaderActivity.this);
                    if (theme >= 1 && theme <= 3) {
                        holder.textView.setTextColor(Color.BLACK);
                    } else {
                        getTheme().resolveAttribute(com.google.android.material.R.attr.colorOnBackground, typedValue, true);
                        holder.textView.setTextColor(typedValue.data);
                    }
                } else {
                    getTheme().resolveAttribute(com.google.android.material.R.attr.colorOnSurface, typedValue, true);
                    holder.textView.setTextColor(typedValue.data);
                }
            }
            
            holder.itemView.setOnClickListener(v -> {
                jumpToChapter(item.getId());
                hideMenu();
            });
        }

        @Override
        public int getItemCount() {
            return displayList.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView textView;
            ViewHolder(TextView itemView) {
                super(itemView);
                textView = itemView;
            }
        }
    }
}

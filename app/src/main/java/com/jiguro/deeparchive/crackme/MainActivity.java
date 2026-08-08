package com.jiguro.deeparchive.crackme;

import android.*;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.*;
import android.net.*;
import android.os.*;
import android.provider.*;
import android.text.*;
import android.text.style.*;
import android.util.*;
import android.view.*;
import android.view.animation.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity {

	private EditText flagInput;
	private Button verifyBtn;
	private TextView resultText;
	private TextView titleText;
	private TextView subTitle;
	private View statusDot;
	private View inputBg;
	private View terminalBorderBg;
	private TextView terminalTitle;
	private ScrollView terminalScrollView;
	private ScrollView mainScrollView;
	private LinearLayout mainLayout;
	private View topSpacer;
	private Runnable cursorBlinkRunnable;
	private boolean cursorVisible = true;

	private Handler handler = new Handler(Looper.getMainLooper());
	private Vibrator vibrator;

	private Typeface terminalFont;
	private Random random = new Random();
	private boolean isVerifying = false;
	private boolean terminalSequenceRunning = false;
	private boolean fakeFlagMode = false;
	// UI锁定状态（终端动画期间禁止操作）
	private boolean uiLocked = false;
	/** 主页面入场动画是否已全部完成（瀑布流浮现） */
	private boolean entranceAnimationComplete = false;
	private LinearLayout finalButtonContainer;

	// 音效
	private SoundPool soundPool;
	private int sfxError;
	private int sfxSuccess;
	private int sfxAlarm;
	private int sfxTyping;
	private MediaPlayer bgmPlayer;

	// 终端配色
	private static final int COLOR_BG = Color.parseColor("#000000");
	private static final int COLOR_CARD = Color.parseColor("#050505");
	private static final int COLOR_BORDER = Color.parseColor("#103010");
	private static final int COLOR_BORDER_ACTIVE = Color.parseColor("#00FF66");
	private static final int COLOR_TEXT_PRIMARY = Color.parseColor("#00FF66");
	private static final int COLOR_TEXT_SECONDARY = Color.parseColor("#00CC55");
	private static final int COLOR_TEXT_HINT = Color.parseColor("#007733");
	private static final int COLOR_ACCENT = Color.parseColor("#00FF66");
	private static final int COLOR_SUCCESS = Color.parseColor("#00FF66");
	private static final int COLOR_ERROR = Color.parseColor("#FF0040");
	private static final int COLOR_STATUS_IDLE = Color.parseColor("#003311");
	private static final int COLOR_STATUS_ACTIVE = Color.parseColor("#00FF66");
	private static final int COLOR_FAKE_FLAG = Color.parseColor("#FFAA00");

	// 验证结果常量
	private static final int VERIFY_FAIL = 0;
	private static final int VERIFY_REAL_FLAG = 1;
	private static final int VERIFY_FAKE_FLAG = 2;

	private static final int PERMISSION_REQUEST_CODE = 1001;
	private Bitmap currentDecryptedBitmap = null;

	// ==================== 串行打字机队列 ====================
	private final LinkedList<String> typeQueue = new LinkedList<String>();
	private boolean isTyping = false;
	private Runnable onTypeQueueEmpty = null;

	private void queueTypeLine(String line) {
		typeQueue.add(line);
		if (!isTyping) {
			processTypeQueue();
		}
	}

	private void processTypeQueue() {
		if (typeQueue.isEmpty()) {
			isTyping = false;
			if (onTypeQueueEmpty != null) {
				onTypeQueueEmpty.run();
				onTypeQueueEmpty = null;
			}
			return;
		}
		isTyping = true;
		final String line = typeQueue.poll();
		typeLineSerial(
				line,
				new Runnable() {
					@Override
					public void run() {
						handler.postDelayed(
								new Runnable() {
									@Override
									public void run() {
										processTypeQueue();
									}
								},
								400
						);
					}
				}
		);
	}

	private void typeLineSerial(final String line, final Runnable onComplete) {
		final String startText = resultText.getText().toString();
		final StringBuilder builder = new StringBuilder(startText);
		if (startText.length() > 0) {
			builder.append("\n");
		}
		final int[] index = { 0 };

		final Runnable typeRunnable = new Runnable() {
			@Override
			public void run() {
				if (index[0] < line.length()) {
					stopCursorBlink();
					builder.append(line.charAt(index[0]));
					resultText.setText(builder.toString());
					scrollToBottom();
					index[0]++;
					startCursorBlink();
					handler.postDelayed(this, 35);
				} else {
					glitchAnimation(resultText);
					updateCursor();
					if (onComplete != null) {
						onComplete.run();
					}
				}
			}
		};
		handler.postDelayed(typeRunnable, 10);
	}

	private void startCursorBlink() {
		stopCursorBlink();
		cursorVisible = true;
		cursorBlinkRunnable = new Runnable() {
			@Override
			public void run() {
				String text = resultText.getText().toString();
				text = text.trim();
				if (cursorVisible) {
					if (text.endsWith("_")) {
						text = text.substring(0, text.length() - 1);
					}
				} else {
					if (!text.endsWith("_")) {
						text = text + "_";
					}
				}
				resultText.setText(text);
				scrollToBottom();
				cursorVisible = !cursorVisible;
				handler.postDelayed(this, 500);
			}
		};
		handler.post(cursorBlinkRunnable);
	}

	private void stopCursorBlink() {
		if (cursorBlinkRunnable != null) {
			handler.removeCallbacks(cursorBlinkRunnable);
			cursorBlinkRunnable = null;
		}
		String text = resultText.getText().toString();
		if (text.endsWith("_")) {
			text = text.substring(0, text.length() - 1);
			resultText.setText(text.trim());
		}
	}

	private void updateCursor() {
		stopCursorBlink();
		String text = resultText.getText().toString();
		if (!text.trim().isEmpty()) {
			startCursorBlink();
		}
	}

	private void scrollToBottom() {
		if (terminalScrollView != null) {
			terminalScrollView.post(
					new Runnable() {
						@Override
						public void run() {
							terminalScrollView.fullScroll(View.FOCUS_DOWN);
						}
					}
			);
		}
	}

	private void clearTypeQueue() {
		typeQueue.clear();
		isTyping = false;
		onTypeQueueEmpty = null;
	}

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		setTheme(R.style.AppTheme);
		requestWindowFeature(Window.FEATURE_NO_TITLE);
		getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
		super.onCreate(savedInstanceState);

		// 真正沉浸式全屏
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			getWindow().setDecorFitsSystemWindows(false);
		}

		// 允许内容延伸到刘海区域
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
			WindowManager.LayoutParams lp = getWindow().getAttributes();

			lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;

			getWindow().setAttributes(lp);
		}

		View decorView = getWindow().getDecorView();

		decorView.setSystemUiVisibility(
				View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
						View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
						View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
						View.SYSTEM_UI_FLAG_FULLSCREEN |
						View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
						View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
		);

		// Java层反调试：检测到调试器直接退出，不显示任何提示
		if (Debug.isDebuggerConnected()) {
			android.os.Process.killProcess(android.os.Process.myPid());
			return;
		}

		vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
		terminalFont = Typeface.MONOSPACE;

		initSound();

		// 根布局
		FrameLayout rootLayout = new FrameLayout(this);
		rootLayout.setBackgroundColor(COLOR_BG);
		rootLayout.setAlpha(0.98f);

		// 主布局
		mainLayout = new LinearLayout(this);
		mainLayout.setOrientation(LinearLayout.VERTICAL);
		mainLayout.setGravity(Gravity.CENTER_HORIZONTAL);
		mainLayout.setPadding(40, 40, 40, 40);

		// 顶部占位
		topSpacer = new View(this);
		topSpacer.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.25f));
		mainLayout.addView(topSpacer);

		// 标题
		titleText = new TextView(this);
		titleText.setText("DEEP-ARCHIVE");
		titleText.setTextSize(30);
		titleText.setTextColor(COLOR_TEXT_PRIMARY);
		titleText.setTypeface(terminalFont);
		titleText.setLetterSpacing(0.15f);
		titleText.setGravity(Gravity.CENTER);
		mainLayout.addView(titleText);

		// 副标题
		subTitle = new TextView(this);
		subTitle.setText(">> 深空记忆库意识恢复接口");
		subTitle.setTextSize(13);
		subTitle.setTextColor(COLOR_TEXT_SECONDARY);
		subTitle.setTypeface(terminalFont);
		subTitle.setPadding(0, 10, 0, 35);
		subTitle.setGravity(Gravity.CENTER);
		mainLayout.addView(subTitle);

		// 帮助按钮
		Button helpBtn = new Button(this);
		helpBtn.setText("[ 任务简报 ]");
		helpBtn.setTypeface(terminalFont);
		helpBtn.setTextColor(COLOR_ACCENT);
		helpBtn.setTextSize(12);
		helpBtn.setAllCaps(false);
		GradientDrawable helpDrawable = new GradientDrawable();
		helpDrawable.setCornerRadius(0);
		helpDrawable.setColor(Color.TRANSPARENT);
		helpDrawable.setStroke(1, COLOR_BORDER);
		helpBtn.setBackground(helpDrawable);
		helpBtn.setPadding(20, 10, 20, 10);
		LinearLayout.LayoutParams helpParams = new LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.WRAP_CONTENT,
				LinearLayout.LayoutParams.WRAP_CONTENT
		);
		helpParams.setMargins(0, 0, 0, 15);
		helpParams.gravity = Gravity.CENTER_HORIZONTAL;
		helpBtn.setLayoutParams(helpParams);
		helpBtn.setOnClickListener(
				new View.OnClickListener() {
					@Override
					public void onClick(View v) {
						showHelpDialog(null);
					}
				}
		);
		mainLayout.addView(helpBtn);

		// 状态指示灯
		FrameLayout statusContainer = new FrameLayout(this);
		statusContainer.setLayoutParams(new LinearLayout.LayoutParams(80, 80));
		statusDot = new View(this);
		statusDot.setLayoutParams(new FrameLayout.LayoutParams(20, 20, Gravity.CENTER));
		GradientDrawable statusDrawable = new GradientDrawable();
		statusDrawable.setShape(GradientDrawable.OVAL);
		statusDrawable.setColor(COLOR_STATUS_IDLE);
		statusDot.setBackground(statusDrawable);
		statusContainer.addView(statusDot);
		mainLayout.addView(statusContainer);

		// 输入框包装层
		LinearLayout inputWrapper = new LinearLayout(this);
		inputWrapper.setOrientation(LinearLayout.VERTICAL);
		LinearLayout.LayoutParams wrapperParams = new LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.MATCH_PARENT,
				LinearLayout.LayoutParams.WRAP_CONTENT
		);
		wrapperParams.setMargins(0, 30, 0, 20);
		inputWrapper.setLayoutParams(wrapperParams);

		// 输入框容器
		FrameLayout inputContainer = new FrameLayout(this);
		inputContainer.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 140));

		// 输入框背景
		inputBg = new View(this);
		GradientDrawable inputDrawable = new GradientDrawable();
		inputDrawable.setCornerRadius(0);
		inputDrawable.setColor(COLOR_CARD);
		inputDrawable.setStroke(2, COLOR_BORDER);
		inputBg.setBackground(inputDrawable);
		inputBg.setLayoutParams(
				new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
		);
		inputContainer.addView(inputBg);

		// 输入框
		flagInput = new EditText(this);
		flagInput.setHint("> 输入最高权限密钥...");
		flagInput.setHintTextColor(COLOR_TEXT_HINT);
		flagInput.setTextColor(COLOR_TEXT_PRIMARY);
		flagInput.setTypeface(terminalFont);
		flagInput.setTextSize(16);
		flagInput.setBackground(null);
		flagInput.setSingleLine(true);
		flagInput.setPadding(30, 0, 30, 0);
		flagInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
		flagInput.setLayoutParams(
				new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
		);
		inputContainer.addView(flagInput);
		inputWrapper.addView(inputContainer);

		// 格式提示
		TextView hint = new TextView(this);
		hint.setText("密钥格式：flag{...}");
		hint.setTextColor(COLOR_TEXT_SECONDARY);
		hint.setTextSize(11);
		hint.setTypeface(terminalFont);
		hint.setPadding(0, 15, 0, 0);
		hint.setGravity(Gravity.CENTER);
		inputWrapper.addView(hint);

		mainLayout.addView(inputWrapper);

		// 验证按钮
		verifyBtn = new Button(this);
		verifyBtn.setText("[ 开始验证 ]");
		verifyBtn.setTypeface(terminalFont);
		verifyBtn.setTextColor(Color.BLACK);
		verifyBtn.setTextSize(15);
		verifyBtn.setAllCaps(false);
		GradientDrawable btnDrawable = new GradientDrawable();
		btnDrawable.setCornerRadius(0);
		btnDrawable.setColor(COLOR_ACCENT);
		verifyBtn.setBackground(btnDrawable);
		verifyBtn.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 130));
		mainLayout.addView(verifyBtn);

		// 当前方向
		final boolean isLandscape =
				getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;

		// 终端包装容器（包含标题栏和边框）
		FrameLayout terminalContainer = new FrameLayout(this);

		LinearLayout.LayoutParams containerParams = new LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.MATCH_PARENT,
				0,
				1.0f
		);

		containerParams.setMargins(0, dpToPx(20), 0, 0);

		terminalContainer.setLayoutParams(containerParams);

		// 终端背景边框
		terminalBorderBg = new View(this);

		GradientDrawable borderDrawable = new GradientDrawable();
		borderDrawable.setCornerRadius(0);
		borderDrawable.setColor(Color.TRANSPARENT);
		borderDrawable.setStroke(2, COLOR_BORDER);

		terminalBorderBg.setBackground(borderDrawable);

		terminalBorderBg.setLayoutParams(
				new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
		);

		terminalContainer.addView(terminalBorderBg);

		// 终端标题栏
		terminalTitle = new TextView(this);

		terminalTitle.setText(">_ DEEP-ARCHIVE TERMINAL");
		terminalTitle.setTextColor(COLOR_TEXT_PRIMARY);
		terminalTitle.setTextSize(11);
		terminalTitle.setTypeface(terminalFont);

		terminalTitle.setPadding(dpToPx(10), dpToPx(6), dpToPx(10), dpToPx(6));

		GradientDrawable titleBg = new GradientDrawable();
		titleBg.setCornerRadius(0);
		titleBg.setColor(COLOR_CARD);
		titleBg.setStroke(1, COLOR_BORDER);

		terminalTitle.setBackground(titleBg);

		FrameLayout.LayoutParams titleParams = new FrameLayout.LayoutParams(
				FrameLayout.LayoutParams.WRAP_CONTENT,
				FrameLayout.LayoutParams.WRAP_CONTENT
		);

		titleParams.setMargins(dpToPx(8), dpToPx(8), 0, 0);

		terminalTitle.setLayoutParams(titleParams);

		terminalContainer.addView(terminalTitle);

		// 终端滚动区域
		terminalScrollView = new ScrollView(this);

		FrameLayout.LayoutParams scrollParams = new FrameLayout.LayoutParams(
				FrameLayout.LayoutParams.MATCH_PARENT,
				FrameLayout.LayoutParams.MATCH_PARENT
		);

		scrollParams.setMargins(0, dpToPx(35), 0, 0);

		terminalScrollView.setLayoutParams(scrollParams);

		terminalScrollView.setVerticalScrollBarEnabled(true);
		terminalScrollView.setScrollbarFadingEnabled(false);

		LinearLayout terminalContentLayout = new LinearLayout(this);

		terminalContentLayout.setOrientation(LinearLayout.VERTICAL);

		terminalContentLayout.setLayoutParams(
				new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT)
		);

		// 结果终端显示区
		resultText = new TextView(this);

		resultText.setTextColor(COLOR_TEXT_SECONDARY);
		resultText.setTextSize(13);
		resultText.setTypeface(terminalFont);

		resultText.setSingleLine(false);

		resultText.setGravity(Gravity.TOP | Gravity.START);

		resultText.setPadding(dpToPx(16), dpToPx(20), dpToPx(16), dpToPx(16));

		resultText.setText("[ 准备就绪 ]");

		resultText.setLayoutParams(
				new LinearLayout.LayoutParams(
						LinearLayout.LayoutParams.MATCH_PARENT,
						LinearLayout.LayoutParams.WRAP_CONTENT
				)
		);

		terminalContentLayout.addView(resultText);

		terminalScrollView.addView(terminalContentLayout);

		terminalContainer.addView(terminalScrollView);

		mainLayout.addView(terminalContainer);

		// 启动光标闪烁
		startCursorBlink();

		// 底部占位
		View bottomSpacer = new View(this);
		bottomSpacer.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 0.4f));
		mainLayout.addView(bottomSpacer);

		// 页脚
		LinearLayout footer = new LinearLayout(this);
		footer.setOrientation(LinearLayout.VERTICAL);
		footer.setGravity(Gravity.CENTER_HORIZONTAL);

		TextView footerText = new TextView(this);
		footerText.setText("Deep Archive Project · JiGuro");
		footerText.setTextColor(COLOR_TEXT_SECONDARY);
		footerText.setTextSize(11);
		footerText.setTypeface(terminalFont);
		footerText.setGravity(Gravity.CENTER);
		footer.addView(footerText);

		LinearLayout links = new LinearLayout(this);
		LinearLayout.LayoutParams linksParams = new LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.WRAP_CONTENT,
				LinearLayout.LayoutParams.WRAP_CONTENT
		);
		linksParams.setMargins(0, 10, 0, 0);
		links.setLayoutParams(linksParams);
		links.setOrientation(LinearLayout.HORIZONTAL);
		links.setGravity(Gravity.CENTER);

		TextView link1 = new TextView(this);
		link1.setText("52POJIE");
		link1.setTextColor(COLOR_ACCENT);
		link1.setTypeface(terminalFont);
		link1.setPadding(18, 8, 18, 8);
		link1.setGravity(Gravity.CENTER);
		link1.setOnClickListener(
				new View.OnClickListener() {
					@Override
					public void onClick(View v) {
						Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.52pojie.cn/?2409414"));
						startActivity(intent);
					}
				}
		);

		TextView separator = new TextView(this);
		separator.setText(" | ");
		separator.setTextColor(COLOR_TEXT_HINT);
		separator.setTypeface(terminalFont);
		separator.setGravity(Gravity.CENTER);

		TextView link2 = new TextView(this);
		link2.setText("MTBBS");
		link2.setTextColor(COLOR_ACCENT);
		link2.setTypeface(terminalFont);
		link2.setPadding(18, 8, 18, 8);
		link2.setGravity(Gravity.CENTER);
		link2.setOnClickListener(
				new View.OnClickListener() {
					@Override
					public void onClick(View v) {
						Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://bbs.binmt.cc/?150978"));
						startActivity(intent);
					}
				}
		);

		links.addView(link1);
		links.addView(separator);
		links.addView(link2);
		footer.addView(links);
		mainLayout.addView(footer);

		// 根据屏幕方向决定布局方式
		if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
			// 横屏：整个页面可滚动
			mainScrollView = new ScrollView(this);

			mainScrollView.setLayoutParams(
					new FrameLayout.LayoutParams(
							FrameLayout.LayoutParams.MATCH_PARENT,
							FrameLayout.LayoutParams.MATCH_PARENT
					)
			);

			mainScrollView.setFillViewport(true);

			mainScrollView.setVerticalScrollBarEnabled(true);

			// 横屏顶部对齐
			mainLayout.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);

			mainLayout.setLayoutParams(
					new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT)
			);

			mainScrollView.addView(mainLayout);

			rootLayout.addView(mainScrollView);
		} else {
			// 竖屏：保持原始布局
			mainLayout.setLayoutParams(
					new FrameLayout.LayoutParams(
							FrameLayout.LayoutParams.MATCH_PARENT,
							FrameLayout.LayoutParams.MATCH_PARENT
					)
			);

			rootLayout.addView(mainLayout);
		}

		setContentView(rootLayout);

		rootLayout.setFitsSystemWindows(false);
		mainLayout.setFitsSystemWindows(false);

		// 检查是否首次启动
		final SharedPreferences prefs = getSharedPreferences("deep_archive_prefs", MODE_PRIVATE);
		final boolean isFirstLaunch = prefs.getBoolean("first_launch", true);

		if (isFirstLaunch) {
			// 首次启动：先显示声明页 → 弹出任务简报 → 用户关闭后开机序列
			showDisclaimer(rootLayout, prefs);
		} else {
			// 非首次：直接进入主页面
			startMusic();
			prepareMainEntrance();
			startMainEntrance(rootLayout);
			// 等入场动画完成后再启动开机序列
			handler.post(
					new Runnable() {
						@Override
						public void run() {
							if (entranceAnimationComplete) {
								startBootSequence();
							} else {
								handler.postDelayed(this, 50);
							}
						}
					}
			);
		}

		// 输入框监听
		flagInput.addTextChangedListener(
				new TextWatcher() {
					@Override
					public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

					@Override
					public void onTextChanged(CharSequence s, int start, int before, int count) {
						updateStatusIndicator(s.length() > 0);
						updateInputBorder(s.length() > 0);
						updateTerminalBorder(s.length() > 0 ? 1 : 0);
					}

					@Override
					public void afterTextChanged(Editable s) {}
				}
		);

		// 验证按钮点击
		verifyBtn.setOnClickListener(
				new View.OnClickListener() {
					@Override
					public void onClick(View v) {
						if (isVerifying || uiLocked || isTyping || terminalSequenceRunning) {
							return;
						}

						hideKeyboard();

						final String input = flagInput.getText().toString().trim();

						if (input.isEmpty()) {
							showResult("[ 检测到无效空值 ]", false);
							shakeAnimation(flagInput);
							hapticError();
							return;
						}

						verifyBtn.setEnabled(false);
						isVerifying = true;
						verifyBtn.setText("[ 正在校验权限 ]");

						terminalPrint("> [ INFO ]正在校验权限...\n> [ INFO ] 正在校验密钥...");
						glitchAnimation(verifyBtn);

						new Thread(
								new Runnable() {
									@Override
									public void run() {
										final int verifyResult = sub_968096(input);

										handler.post(
												new Runnable() {
													@Override
													public void run() {
														verifyBtn.setEnabled(true);
														isVerifying = false;

														if (verifyResult == VERIFY_REAL_FLAG) {
															verifyBtn.setText("[ 开始验证 ]");
															successAnimation();
															resultText.setText("");
															scrollToBottom();
															startTerminalSequence();
															hapticSuccess();
														} else if (verifyResult == VERIFY_FAKE_FLAG) {
															verifyBtn.setText("[ 正在校验权限 ]");
															fakeFlagMode = true;
															handleFakeFlagSuccess(input);
														} else {
															verifyBtn.setText("[ 开始验证 ]");
															showResult("[ 权限验证失败 ]", false);
															appendTerminalLine("> [ SYSTEM ] 未找到匹配的身份密钥");
															appendTerminalLine("> [ SYSTEM ] 当前权限等级不足");
															shakeAnimation(flagInput);
															glitchAnimation(flagInput);
															hapticError();
														}
													}
												}
										);
									}
								}
						)
								.start();
					}
				}
		);
	}

	// ==================== 假Flag处理逻辑 ====================

	private void handleFakeFlagSuccess(final String inputFlag) {
		playSFX(sfxSuccess);
		hapticSuccess();

		if (bgmPlayer != null && bgmPlayer.isPlaying()) {
			bgmPlayer.pause();
		}

		resultText.setTextColor(COLOR_FAKE_FLAG);
		GradientDrawable fakeDrawable = new GradientDrawable();
		fakeDrawable.setCornerRadius(0);
		fakeDrawable.setColor(COLOR_FAKE_FLAG);
		verifyBtn.setBackground(fakeDrawable);
		verifyBtn.setTextColor(Color.BLACK);
		verifyBtn.setText("[ 检测到未知凭证 ]");

		GradientDrawable inputDrawable = new GradientDrawable();
		inputDrawable.setCornerRadius(0);
		inputDrawable.setColor(COLOR_CARD);
		inputDrawable.setStroke(2, COLOR_FAKE_FLAG);
		inputBg.setBackground(inputDrawable);

		updateTerminalBorder(4);
		startFakeTerminalSequence(inputFlag);
	}

	private void startFakeTerminalSequence(final String inputFlag) {
		setUILocked(true);
		if (terminalSequenceRunning) return;
		terminalSequenceRunning = true;

		resultText.setText("");
		scrollToBottom();

		// 从so获取解密后的终端文本
		final String[] lines = sub_460339(inputFlag);

		if (lines == null || lines.length == 0) {
			// 检测到应用修改或key不匹配
			appendTerminalLine("> [ ERROR ] 检测到应用修改");
			appendTerminalLine("> [ ERROR ] 安全校验失败");
			appendTerminalLine("> [ ERROR ] 终端会话已终止");
			setUILocked(false);
			terminalSequenceRunning = false;
			return;
		}

		for (String line : lines) {
			queueTypeLine(line);
		}

		onTypeQueueEmpty = new Runnable() {
			@Override
			public void run() {
				handler.postDelayed(
						new Runnable() {
							@Override
							public void run() {
								showEncryptedImage(inputFlag);
							}
						},
						1500
				);
			}
		};
	}

	private void showEncryptedImage(final String decryptionKey) {
		try {
			InputStream is = getResources().openRawResource(R.raw.rundll32);

			ByteArrayOutputStream baos = new ByteArrayOutputStream();

			byte[] buffer = new byte[4096];

			int len;

			while ((len = is.read(buffer)) != -1) {
				baos.write(buffer, 0, len);
			}

			is.close();

			byte[] encryptedData = baos.toByteArray();

			byte[] decryptedData = sub_979970(encryptedData, decryptionKey);

			if (decryptedData == null) {
				appendTerminalLine("> [ ERROR ] 解密任务失败");
				appendTerminalLine("> [ ERROR ] 数据流损坏");

				return;
			}

			Bitmap bitmap = BitmapFactory.decodeByteArray(decryptedData, 0, decryptedData.length);

			if (bitmap == null) {
				appendTerminalLine("> [ ERROR ] 文件格式错误");
				appendTerminalLine("> [ ERROR ] 解密密钥不匹配");

				return;
			}

			// 保存当前图片引用
			currentDecryptedBitmap = bitmap;

			final FrameLayout decorView = (FrameLayout) getWindow().getDecorView();

			// 黑色遮罩层
			final View overlay = new View(this);

			overlay.setBackgroundColor(Color.BLACK);

			overlay.setAlpha(0f);

			FrameLayout.LayoutParams overlayParams = new FrameLayout.LayoutParams(
					FrameLayout.LayoutParams.MATCH_PARENT,
					FrameLayout.LayoutParams.MATCH_PARENT
			);

			overlay.setLayoutParams(overlayParams);

			overlay.setClickable(true);

			decorView.addView(overlay);

			// 图片
			final ImageView imageView = new ImageView(this);

			imageView.setImageBitmap(bitmap);

			imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);

			imageView.setAlpha(0f);

			imageView.setScaleX(0.1f);

			imageView.setScaleY(0.1f);

			FrameLayout.LayoutParams imgParams = new FrameLayout.LayoutParams(
					FrameLayout.LayoutParams.MATCH_PARENT,
					FrameLayout.LayoutParams.MATCH_PARENT
			);

			imgParams.setMargins(40, 40, 40, 40);

			imageView.setLayoutParams(imgParams);

			decorView.addView(imageView);

			// 顶部保存提示
			final TextView saveHint = new TextView(this);

			saveHint.setText("[ 长按图片保存到相册 ]");

			saveHint.setTextColor(COLOR_FAKE_FLAG);

			saveHint.setTypeface(terminalFont);

			saveHint.setTextSize(12);

			saveHint.setAlpha(0f);

			saveHint.setGravity(Gravity.CENTER | Gravity.TOP);

			saveHint.setPadding(0, 80, 0, 0);

			FrameLayout.LayoutParams saveHintParams = new FrameLayout.LayoutParams(
					FrameLayout.LayoutParams.MATCH_PARENT,
					FrameLayout.LayoutParams.WRAP_CONTENT
			);

			saveHintParams.gravity = Gravity.TOP;

			saveHint.setLayoutParams(saveHintParams);

			decorView.addView(saveHint);

			// 底部退出提示
			final TextView closeHint = new TextView(this);

			closeHint.setText("[ 点击屏幕以返回 ]");

			closeHint.setTextColor(COLOR_FAKE_FLAG);

			closeHint.setTypeface(terminalFont);

			closeHint.setTextSize(12);

			closeHint.setAlpha(0f);

			closeHint.setGravity(Gravity.CENTER | Gravity.BOTTOM);

			closeHint.setPadding(0, 0, 0, 60);

			FrameLayout.LayoutParams hintParams = new FrameLayout.LayoutParams(
					FrameLayout.LayoutParams.MATCH_PARENT,
					FrameLayout.LayoutParams.WRAP_CONTENT
			);

			hintParams.gravity = Gravity.BOTTOM;

			closeHint.setLayoutParams(hintParams);

			decorView.addView(closeHint);

			// 入场动画
			overlay
					.animate()
					.alpha(1f)
					.setDuration(400)
					.withEndAction(
							new Runnable() {
								@Override
								public void run() {
									startImageGlitchReveal(imageView);

									handler.postDelayed(
											new Runnable() {
												@Override
												public void run() {
													if (bgmPlayer != null) {
														bgmPlayer.seekTo(0);

														bgmPlayer.start();
													}
												}
											},
											2000
									);

									handler.postDelayed(
											new Runnable() {
												@Override
												public void run() {
													closeHint.animate().alpha(0.7f).setDuration(500).start();

													saveHint.animate().alpha(0.7f).setDuration(500).start();
												}
											},
											2000
									);
								}
							}
					)
					.start();

			// =========================
			// 修复后的手势逻辑
			// =========================

			final boolean[] isLongPress = new boolean[] { false };

			final GestureDetector gestureDetector = new GestureDetector(
					MainActivity.this,
					new GestureDetector.SimpleOnGestureListener() {
						@Override
						public boolean onDown(MotionEvent e) {
							isLongPress[0] = false;

							return true;
						}

						@Override
						public void onLongPress(MotionEvent e) {
							isLongPress[0] = true;

							hapticSuccess();

							saveImageToGallery();
						}

						@Override
						public boolean onSingleTapConfirmed(MotionEvent e) {
							// 不处理
							// 交给 overlay
							return false;
						}
					}
			);

			// =========================
			// 关闭对话框的 runnable（必须在 OnTouchListener 之前声明）
			// =========================

			final Runnable dismissRunnable = new Runnable() {
				@Override
				public void run() {
					overlay.animate().alpha(0f).setDuration(300).start();

					imageView
							.animate()
							.alpha(0f)
							.scaleX(0.5f)
							.scaleY(0.5f)
							.setDuration(300)
							.withEndAction(
									new Runnable() {
										@Override
										public void run() {
											decorView.removeView(overlay);

											decorView.removeView(imageView);

											decorView.removeView(closeHint);

											decorView.removeView(saveHint);

											currentDecryptedBitmap = null;

											resetUIState();
										}
									}
							)
							.start();
				}
			};

			// =========================

			imageView.setOnTouchListener(
					new View.OnTouchListener() {
						@Override
						public boolean onTouch(View v, MotionEvent event) {
							gestureDetector.onTouchEvent(event);

							switch (event.getAction()) {
								case MotionEvent.ACTION_DOWN:
									isLongPress[0] = false;
									return true; // 必须返回 true，表明此 View 要接管触摸序列
								case MotionEvent.ACTION_UP:
									if (isLongPress[0]) {
										// 长按后抬手——吞掉事件，不触发 dismiss
										isLongPress[0] = false;
										return true;
									}

									// 短按（单击）——直接关闭对话框，不交给 overlay
									handler.removeCallbacks(dismissRunnable);
									dismissRunnable.run();
									return true;
								case MotionEvent.ACTION_CANCEL:
									return true;
							}

							return true;
						}
					}
			);

			// =========================

			// 点击黑色区域退出
			overlay.setOnClickListener(
					new View.OnClickListener() {
						@Override
						public void onClick(View v) {
							handler.removeCallbacks(dismissRunnable);

							dismissRunnable.run();
						}
					}
			);
		} catch (IOException e) {
			appendTerminalLine("> [ ERROR ] 资源加载错误：" + e.getMessage());

			resetUIState();
		}
	}

	// 检查存储权限（Android 6.0+ 需要运行时权限）
	private boolean checkStoragePermission() {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			// Android 10+ 使用 MediaStore，不需要 WRITE_EXTERNAL_STORAGE
			return true;
		}
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
			if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
				// 使用原生 API 请求权限
				requestPermissions(
						new String[] { Manifest.permission.WRITE_EXTERNAL_STORAGE },
						PERMISSION_REQUEST_CODE
				);
				return false;
			}
		}
		return true;
	}

	// 处理权限请求结果
	@Override
	public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
		super.onRequestPermissionsResult(requestCode, permissions, grantResults);
		if (requestCode == PERMISSION_REQUEST_CODE) {
			if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
				saveImageToGallery();
			} else {
				showCustomToastLong("需要存储权限才能保存图片到相册");
			}
		}
	}

	private void saveImageToGallery() {
		if (currentDecryptedBitmap == null || currentDecryptedBitmap.isRecycled()) {
			showCustomToast("图片已失效，无法保存");
			return;
		}

		// 检查权限（Android 9 及以下需要）
		if (!checkStoragePermission()) {
			return; // 等待权限回调
		}

		// 显示保存中提示
		showCustomToast("正在保存 JiGuro's Note...");

		boolean success = false;
		String savedPath = "";

		try {
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
				// Android 10+ 使用 MediaStore API
				ContentValues values = new ContentValues();
				values.put(MediaStore.Images.Media.DISPLAY_NAME, "JiGuro's_Note.png");
				values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
				values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/DeepArchive");
				values.put(MediaStore.Images.Media.IS_PENDING, 1);

				Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
				if (uri != null) {
					OutputStream out = null;
					try {
						out = getContentResolver().openOutputStream(uri);
						if (out != null) {
							currentDecryptedBitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
							out.flush();
						}
					} finally {
						if (out != null) {
							try {
								out.close();
							} catch (IOException e) {}
						}
					}
					values.clear();
					values.put(MediaStore.Images.Media.IS_PENDING, 0);
					getContentResolver().update(uri, values, null, null);
					success = true;
					savedPath = "Pictures/DeepArchive/JiGuro's_Note.png";
				}
			} else {
				// Android 9 及以下使用传统方式
				File picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES);
				File appDir = new File(picturesDir, "DeepArchive");
				if (!appDir.exists()) {
					appDir.mkdirs();
				}

				File file = new File(appDir, "JiGuro's_Note.png");
				FileOutputStream out = null;
				try {
					out = new FileOutputStream(file);
					currentDecryptedBitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
					out.flush();
				} finally {
					if (out != null) {
						try {
							out.close();
						} catch (IOException e) {}
					}
				}

				// 通知相册扫描新文件
				Uri contentUri = Uri.fromFile(file);
				Intent mediaScanIntent = new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, contentUri);
				sendBroadcast(mediaScanIntent);

				success = true;
				savedPath = file.getAbsolutePath();
			}
		} catch (Exception e) {
			Log.e("DeepArchive", "保存图片失败", e);
			success = false;
		}

		if (success) {
			showCustomToastLong("已保存到相册: " + savedPath);
		} else {
			showCustomToastLong("保存失败，请检查存储权限");
		}
	}

	private void startImageGlitchReveal(final ImageView imageView) {
		final long startTime = System.currentTimeMillis();
		final long duration = 1500;

		imageView.setAlpha(1f);

		final Runnable glitchRunnable = new Runnable() {
			@Override
			public void run() {
				long elapsed = System.currentTimeMillis() - startTime;

				if (elapsed < duration) {
					float progress = (float) elapsed / duration;

					float scale = 0.1f + 0.9f * progress;
					imageView.setScaleX(scale);
					imageView.setScaleY(scale);

					if (random.nextFloat() < 0.3f) {
						float offsetX = (random.nextFloat() - 0.5f) * 40 * (1 - progress);
						float offsetY = (random.nextFloat() - 0.5f) * 20 * (1 - progress);
						imageView.setTranslationX(offsetX);
						imageView.setTranslationY(offsetY);
					} else {
						imageView.setTranslationX(0);
						imageView.setTranslationY(0);
					}

					if (random.nextFloat() < 0.2f) {
						int colorShift = random.nextInt(3);
						if (colorShift == 0) imageView.setColorFilter(Color.argb(50, 255, 0, 0));
						else if (colorShift == 1) imageView.setColorFilter(Color.argb(50, 0, 255, 0));
						else imageView.setColorFilter(Color.argb(50, 0, 0, 255));
					} else {
						imageView.clearColorFilter();
					}

					handler.postDelayed(this, 50);
				} else {
					imageView.setScaleX(1f);
					imageView.setScaleY(1f);
					imageView.setTranslationX(0);
					imageView.setTranslationY(0);
					imageView.clearColorFilter();

					startImageBreathing(imageView);
				}
			}
		};

		handler.post(glitchRunnable);
	}

	private void startImageBreathing(final ImageView imageView) {
		final Runnable breatheRunnable = new Runnable() {
			boolean increasing = false;
			float scale = 1.0f;

			@Override
			public void run() {
				if (increasing) {
					scale += 0.003f;
					if (scale >= 1.03f) {
						scale = 1.03f;
						increasing = false;
					}
				} else {
					scale -= 0.003f;
					if (scale <= 0.97f) {
						scale = 0.97f;
						increasing = true;
					}
				}
				imageView.setScaleX(scale);
				imageView.setScaleY(scale);
				handler.postDelayed(this, 50);
			}
		};
		handler.postDelayed(breatheRunnable, 100);
	}

	private void resetUIState() {
		setUILocked(false);
		fakeFlagMode = false;
		terminalSequenceRunning = false;

		resultText.setTextColor(COLOR_TEXT_SECONDARY);

		// 使用打字机队列逐行输出，保持动画一致性
		resultText.setText("");
		queueTypeLine("[ 准备就绪 ]");
		queueTypeLine("> [ SYSTEM ] 等待权限验证");

		GradientDrawable btnDrawable = new GradientDrawable();
		btnDrawable.setCornerRadius(0);
		btnDrawable.setColor(COLOR_ACCENT);
		verifyBtn.setBackground(btnDrawable);
		verifyBtn.setTextColor(Color.BLACK);
		verifyBtn.setText("[ 开始验证 ]");

		GradientDrawable inputDrawable = new GradientDrawable();
		inputDrawable.setCornerRadius(0);
		inputDrawable.setColor(COLOR_CARD);
		inputDrawable.setStroke(2, COLOR_BORDER);
		inputBg.setBackground(inputDrawable);

		flagInput.setText("");
		updateStatusIndicator(false);
		updateTerminalBorder(0);
	}

	private void showHelpDialog(final Runnable onDismiss) {
		FrameLayout dialogRoot = new FrameLayout(this);
		dialogRoot.setBackgroundColor(Color.parseColor("#CC000000"));

		LinearLayout dialogCard = new LinearLayout(this);
		dialogCard.setOrientation(LinearLayout.VERTICAL);
		dialogCard.setPadding(40, 40, 40, 40);

		GradientDrawable cardBorder = new GradientDrawable();
		cardBorder.setCornerRadius(0);
		cardBorder.setColor(COLOR_CARD);
		cardBorder.setStroke(2, COLOR_BORDER_ACTIVE);
		dialogCard.setBackground(cardBorder);

		FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(
				FrameLayout.LayoutParams.MATCH_PARENT,
				FrameLayout.LayoutParams.WRAP_CONTENT
		);
		cardParams.setMargins(40, 80, 40, 80);
		cardParams.gravity = Gravity.CENTER;
		dialogCard.setLayoutParams(cardParams);

		// 标题（固定，不滚动）
		TextView dialogTitle = new TextView(this);
		dialogTitle.setText("> 任务简报");
		dialogTitle.setTextColor(COLOR_SUCCESS);
		dialogTitle.setTextSize(18);
		dialogTitle.setTypeface(terminalFont);
		dialogTitle.setLetterSpacing(0.1f);
		dialogTitle.setGravity(Gravity.CENTER);
		dialogTitle.setPadding(0, 0, 0, 25);
		dialogCard.addView(dialogTitle);

		// 分割线（固定）
		View divider = new View(this);
		divider.setBackgroundColor(COLOR_BORDER);
		divider.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
		dialogCard.addView(divider);

		// 中间内容区域 - 使用 ScrollView 包裹，可滚动
		ScrollView contentScrollView = new ScrollView(this);
		LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.MATCH_PARENT,
				0,
				1.0f
		);
		scrollParams.setMargins(0, 0, 0, 0);
		contentScrollView.setLayoutParams(scrollParams);
		contentScrollView.setVerticalScrollBarEnabled(true);
		contentScrollView.setScrollbarFadingEnabled(false);

		TextView dialogContent = new TextView(this);
		dialogContent.setText(
						"\n[ 时间 ]\n\n" +
						"公元 2157 年\n\n" +
						"[ 背景 ]\n\n" +
						"早在 10 年前，人类已经可以将意识上传至轨道服务器，并在宇宙中长期漂流，实现了某种意义上的永生。\n\n" +
						"一位代号为 “JiGuro” 的程序员，编写了意识上传和恢复的底层代码，也成为了该项目的开创者。他立志要上传所有人类的意识，并将这个宏伟的计划命名为 “深空记忆库计划（Deep Archive Project）”。\n\n" +
						"项目一开始运转良好，源源不断的人选择把自己的记忆上传，托管在轨道空间站 “厄瑞玻斯” （EREBOS，内部编号：45524542）上，并在空间站的休眠仓进行休眠，直到他们设定的时间为止。\n" +
						"一切看起来是那么的美好，项目未来充满了无限的希望。\n\n" +
						"不过，好景不长，一次致命失误使项目失控。\n" +
						"空间站与地球失联，在宇宙中孤单漂泊。\n" +
						"所有参与者的意识数据被永久封存，JiGuro 也不知身在何处，至今生死不明。\n\n" +
						"你是空间站内，最后仍能行动的工程师。你主动背上了解开程序、恢复意识的任务，即使你自己的记忆也已丢失。只有恢复了所有意识信息，空间站才有机会与地球重连并返回地球。\n\n" +
						"为了防止数据库被入侵，JiGuro 留下了最后一道验证程序，至今无人破解。你只有拿到密钥获取系统最高权限后，才能恢复记忆。\n" +
						"你拿起手边的电脑和手机，打开了这个尘封已久的程序，准备接受来自 JiGuro 的挑战。\n\n" +
						"[ 规则 ]\n\n" +
						"> 禁止修改 APK 文件\n" +
						"> 禁止使用爆破工具\n" +
						"> 尽量使用静态分析\n" +
						"> 允许动态分析\n\n" +
						"[ 当前任务 ]\n\n" +
						"通过逆向程序找出密钥，恢复数据库最高权限，重新连接深空记忆库。\n\n" +
						"[ 难度 ]\n\n" +
						"★★★★☆ 较难\n\n" +
						"[ 提示 ]\n\n" +
						"> 程序中的任何文字和故事情节都很重要，每句话都可能藏着解题的关键。\n" +
						"> 部分记忆可能被伪造，部分信息可能存在误导。\n" +
						"> 秘密可能不止一个。\n" +
						"> 不要轻易相信，你看到的一切。\n\n" +
						"[ 关于 ]\n\n" +
						"作者：\n" +
						"JiGuro\n\n" +
						"仓库：\n" +
						"https://github.com/JiGuroLGC/Deep-Archive\n\n" +
						"声明：\n" +
						"本软件内剧情、故事内容均为虚构，如有雷同，纯属巧合\n" +
						"该逆向游戏仅用作学习交流使用，请勿过度解读\n" +
						"版权所有 © 2026 JiGuro\n" +
						"禁止用作商业及违法用途\n"
		);
		dialogContent.setTextColor(COLOR_TEXT_PRIMARY);
		dialogContent.setTextSize(13);
		dialogContent.setTypeface(terminalFont);
		dialogContent.setLineSpacing(0, 1.3f);
		dialogContent.setPadding(0, 20, 0, 20);

		contentScrollView.addView(dialogContent);
		dialogCard.addView(contentScrollView);

		// 分割线（固定）
		View divider2 = new View(this);
		divider2.setBackgroundColor(COLOR_BORDER);
		divider2.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
		dialogCard.addView(divider2);

		// 关闭按钮（固定，不滚动）
		Button closeBtn = new Button(this);
		closeBtn.setText("[ 关闭 ]");
		closeBtn.setTypeface(terminalFont);
		closeBtn.setTextColor(Color.BLACK);
		closeBtn.setTextSize(14);
		closeBtn.setAllCaps(false);
		GradientDrawable closeDrawable = new GradientDrawable();
		closeDrawable.setCornerRadius(0);
		closeDrawable.setColor(COLOR_ACCENT);
		closeBtn.setBackground(closeDrawable);
		closeBtn.setPadding(30, 20, 30, 20);

		LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.MATCH_PARENT,
				100
		);
		closeParams.setMargins(0, 25, 0, 0);
		closeBtn.setLayoutParams(closeParams);

		dialogCard.addView(closeBtn);
		dialogRoot.addView(dialogCard);

		final Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
		dialog
				.getWindow()
				.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
		dialog.setContentView(dialogRoot);
		dialog.setCancelable(true);

		closeBtn.setOnClickListener(
				new View.OnClickListener() {
					@Override
					public void onClick(View v) {
						dialog.dismiss();
					}
				}
		);

		dialogRoot.setOnClickListener(
				new View.OnClickListener() {
					@Override
					public void onClick(View v) {
						dialog.dismiss();
					}
				}
		);

		dialogCard.setAlpha(0f);
		dialogCard.setScaleX(0.9f);
		dialogCard.setScaleY(0.9f);
		dialogCard.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).start();

		Window dialogWindow = dialog.getWindow();

		if (dialogWindow != null) {
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
				dialogWindow.setDecorFitsSystemWindows(false);
			}

			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
				WindowManager.LayoutParams lp = dialogWindow.getAttributes();

				lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;

				dialogWindow.setAttributes(lp);
			}

			View decorView = dialogWindow.getDecorView();

			decorView.setSystemUiVisibility(
					View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
							View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
							View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
							View.SYSTEM_UI_FLAG_FULLSCREEN |
							View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
							View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
			);

			dialogWindow.setStatusBarColor(Color.TRANSPARENT);
		}

		dialog.show();

		// 对话框关闭回调
		if (onDismiss != null) {
			dialog.setOnDismissListener(
					new DialogInterface.OnDismissListener() {
						@Override
						public void onDismiss(DialogInterface d) {
							onDismiss.run();
						}
					}
			);
		}
	}

	/** 首次启动声明页：渐显 → 停留2秒 → 渐隐 → 弹出任务简报 */
	private void showDisclaimer(final FrameLayout rootLayout, final SharedPreferences prefs) {
		// 全屏覆盖层
		final FrameLayout overlay = new FrameLayout(this);
		overlay.setLayoutParams(
				new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
		);
		overlay.setBackgroundColor(COLOR_BG);
		overlay.setAlpha(1f);
		rootLayout.addView(overlay);

		// 声明文本容器（居中）
		LinearLayout textContainer = new LinearLayout(this);
		textContainer.setOrientation(LinearLayout.VERTICAL);
		textContainer.setGravity(Gravity.CENTER);
		FrameLayout.LayoutParams containerParams = new FrameLayout.LayoutParams(
				FrameLayout.LayoutParams.MATCH_PARENT,
				FrameLayout.LayoutParams.WRAP_CONTENT
		);
		containerParams.gravity = Gravity.CENTER;
		textContainer.setLayoutParams(containerParams);

		String[] lines = new String[] {
				"本软件内剧情、故事内容均为虚构，如有雷同，纯属巧合",
				"该逆向游戏仅用作学习交流使用，请勿过度解读",
				"版权所有 © 2026 JiGuro",
				"禁止用作商业及违法用途"
		};

		for (int i = 0; i < lines.length; i++) {
			TextView tv = new TextView(this);
			tv.setText(lines[i]);
			tv.setTextColor(COLOR_TEXT_SECONDARY);
			tv.setTextSize(14);
			tv.setTypeface(terminalFont);
			tv.setGravity(Gravity.CENTER);
			int padH = dpToPx(40);
			int padV = (i < lines.length - 1) ? dpToPx(30) : 0;
			tv.setPadding(padH, 0, padH, padV);
			tv.setAlpha(0f);
			textContainer.addView(tv);
		}

		overlay.addView(textContainer);

		final int childCount = textContainer.getChildCount();

		// [阶段1] 逐行渐显（每行间隔300ms，渐显时间1000ms）
		for (int i = 0; i < childCount; i++) {
			textContainer.getChildAt(i).animate().alpha(1f).setDuration(1000).setStartDelay(i * 300).start();
		}

		long fadeInDuration = childCount * 300 + 1000; // ~2200ms
		long holdDuration = 2000;

		handler.postDelayed(
				new Runnable() {
					@Override
					public void run() {
						// [阶段2] 渐隐所有文本（800ms）
						for (int i = 0; i < childCount; i++) {
							textContainer.getChildAt(i).animate().alpha(0f).setDuration(800).start();
						}

						// [阶段3] 渐隐完成后移除覆盖层
						handler.postDelayed(
								new Runnable() {
									@Override
									public void run() {
										// 标记非首次启动
										prefs.edit().putBoolean("first_launch", false).apply();

										// 先设置动画起始状态（覆盖层还在，用户看不到）
										prepareMainEntrance();

										// 移除覆盖层
										rootLayout.removeView(overlay);

										// 播放音乐 + 入场动画
										startMusic();
										startMainEntrance(rootLayout);

										// 再等300ms确保文字完全消失后才弹出任务简报
										handler.postDelayed(
												new Runnable() {
													@Override
													public void run() {
														showHelpDialog(
																new Runnable() {
																	@Override
																	public void run() {
																		// 等入场动画全部执行完后再开始输出命令行文本
																		if (entranceAnimationComplete) {
																			startBootSequence();
																		} else {
																			handler.postDelayed(this, 50);
																		}
																	}
																}
														);
													}
												},
												300
										);
									}
								},
								800
						);
					}
				},
				fadeInDuration + holdDuration
		);
	}

	/** 在覆盖层移除前设好动画起始状态：锁定UI + 清空终端 + 所有子元素隐藏+下移 */
	private void prepareMainEntrance() {
		setUILocked(true);

		// 清空命令行初始文本，终端窗口浮现时内部是空的
		resultText.setText("");
		stopCursorBlink();

		int childCount = mainLayout.getChildCount();
		for (int i = 0; i < childCount; i++) {
			View child = mainLayout.getChildAt(i);
			if (child == topSpacer) continue; // 跳过顶部占位
			child.setAlpha(0f);
			child.setTranslationY(dpToPx(18)); // 从下方18dp位置浮现
		}
	}

	/** 主页面入场动画：子元素从上到下依次渐显浮现 + CRT 闪烁 */
	private void startMainEntrance(final FrameLayout rootLayout) {
		setUILocked(true);

		int childCount = mainLayout.getChildCount();
		int delay = 0;
		final int staggerInterval = 80; // 每个元素间隔80ms

		for (int i = 0; i < childCount; i++) {
			View child = mainLayout.getChildAt(i);
			if (child == topSpacer) continue; // 跳过顶部占位
			final View target = child;
			final boolean isVerifyBtn = (child == verifyBtn);
			final int currentDelay = delay;
			handler.postDelayed(
					new Runnable() {
						@Override
						public void run() {
							// 验证按钮慢慢浮现但保持置灰（alpha=0.5），其余元素正常渐显
							float targetAlpha = isVerifyBtn ? 0.5f : 1.0f;
							target.animate().alpha(targetAlpha).translationY(0f).setDuration(400).start();
						}
					},
					currentDelay
			);
			delay += staggerInterval;
		}

		// 所有元素都浮现完后标记完成 + 启动 CRT 闪烁
		final int totalAnimationTime = delay + 500;
		handler.postDelayed(
				new Runnable() {
					@Override
					public void run() {
						entranceAnimationComplete = true;
						startCRTAnimation(rootLayout);
					}
				},
				totalAnimationTime
		);
	}

	private void initSound() {
		AudioAttributes attrs = new AudioAttributes.Builder()
				.setUsage(AudioAttributes.USAGE_GAME)
				.setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
				.build();

		soundPool = new SoundPool.Builder().setMaxStreams(5).setAudioAttributes(attrs).build();

		sfxError = soundPool.load(this, R.raw.error_buzzer, 1);
		sfxSuccess = soundPool.load(this, R.raw.success_beep, 1);
		sfxAlarm = soundPool.load(this, R.raw.self_destruct_alarm, 1);
		sfxTyping = soundPool.load(this, R.raw.typing_click, 1);

		// BGM 预先加载，但不自动播放（声明页结束后才开始播放）
		bgmPlayer = MediaPlayer.create(this, R.raw.bgm_ambient);
		if (bgmPlayer != null) {
			bgmPlayer.setLooping(true);
		}
	}

	/** 声明页结束后开始播放背景音乐 */
	private void startMusic() {
		if (bgmPlayer != null && !bgmPlayer.isPlaying()) {
			bgmPlayer.start();
		}
	}

	private void playSFX(int soundId) {
		if (soundPool != null && soundId != 0) {
			soundPool.play(soundId, 1.0f, 1.0f, 1, 0, 1.0f);
		}
	}

	private void startBootSequence() {
		// 启动动画期间锁定UI
		setUILocked(true);

		final String[] bootLines = new String[] {
				"[ 准备就绪 ]",
				"> [ INFO ] 正在连接空间站...",
				"> [ INFO ] 正在恢复意识存档索引...",
				"> [ INFO ] 正在挂载记忆分区...",
				"> [ INFO ] 检测到加密人格数据...",
				"> [ SYSTEM ] 隔离协议已启用",
				"> [ SYSTEM ] 深空记忆库已锁定",
				"> [ SYSTEM ] 等待权限验证"
		};

		resultText.setText("");

		for (String line : bootLines) {
			queueTypeLine(line);
		}

		onTypeQueueEmpty = new Runnable() {
			@Override
			public void run() {
				// 启动动画结束后恢复UI
				setUILocked(false);

				if (this == onTypeQueueEmpty) {
					startCursorBlink();
				}
			}
		};
	}

	private void startTerminalSequence() {
		setUILocked(true);
		resultText.setTextColor(COLOR_SUCCESS);

		if (terminalSequenceRunning) {
			return;
		}
		terminalSequenceRunning = true;

		resultText.setText("");
		scrollToBottom();

		// 从so获取解密后的终端文本 (需要真flag)
		// 注意：这里需要从verify流程中传递真flag，或重新获取输入
		final String realFlag = flagInput.getText().toString().trim();
		final String[] lines = sub_400996(realFlag);

		if (lines == null || lines.length == 0) {
			appendTerminalLine("> [ ERROR ] 检测到应用修改");
			appendTerminalLine("> [ ERROR ] 安全校验失败");
			appendTerminalLine("> [ ERROR ] 终端会话已终止");
			setUILocked(false);
			terminalSequenceRunning = false;
			return;
		}

		for (String line : lines) {
			queueTypeLine(line);
		}

		onTypeQueueEmpty = new Runnable() {
			@Override
			public void run() {
				handler.postDelayed(
						new Runnable() {
							@Override
							public void run() {
								startSystemCrash();
							}
						},
						1200
				);
			}
		};
	}

	// ==================== 新增：过渡命令行页面 ====================

	private void showTransitionTerminal() {
		final FrameLayout decorView = (FrameLayout) getWindow().getDecorView();
		final ViewGroup contentView = decorView.findViewById(android.R.id.content);

		if (contentView != null) {
			contentView.removeAllViews();
			contentView.setBackgroundColor(Color.BLACK);
		}
		decorView.setBackgroundColor(Color.BLACK);

		// 根布局 - 用于居中放置终端
		final FrameLayout rootContainer = new FrameLayout(this);
		rootContainer.setLayoutParams(
				new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
		);
		rootContainer.setBackgroundColor(Color.BLACK);

		// 创建放大的终端容器（居中，四周留边距）
		final FrameLayout terminalContainer = new FrameLayout(this);

		// 计算终端尺寸：宽度为屏幕宽度的85%，高度为屏幕高度的60%，居中
		int screenWidth = getResources().getDisplayMetrics().widthPixels;
		int screenHeight = getResources().getDisplayMetrics().heightPixels;
		int terminalWidth = (int) (screenWidth * 0.85);
		int terminalHeight = (int) (screenHeight * 0.60);

		FrameLayout.LayoutParams terminalParams = new FrameLayout.LayoutParams(terminalWidth, terminalHeight);
		terminalParams.gravity = Gravity.CENTER;
		terminalContainer.setLayoutParams(terminalParams);

		// 终端背景边框（与主页面一致，但使用SUCCESS颜色表示已通过验证）
		final View terminalBorderBg = new View(this);
		GradientDrawable borderDrawable = new GradientDrawable();
		borderDrawable.setCornerRadius(0);
		borderDrawable.setColor(Color.TRANSPARENT);
		borderDrawable.setStroke(2, COLOR_SUCCESS);
		terminalBorderBg.setBackground(borderDrawable);
		terminalBorderBg.setLayoutParams(
				new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
		);
		terminalContainer.addView(terminalBorderBg);

		// 终端标题栏（与主页面一致）
		final TextView terminalTitle = new TextView(this);
		terminalTitle.setText(">_ DEEP-ARCHIVE TERMINAL");
		terminalTitle.setTextColor(COLOR_TEXT_PRIMARY);
		terminalTitle.setTextSize(11);
		terminalTitle.setTypeface(terminalFont);
		terminalTitle.setPadding(dpToPx(10), dpToPx(6), dpToPx(10), dpToPx(6));

		GradientDrawable titleBg = new GradientDrawable();
		titleBg.setCornerRadius(0);
		titleBg.setColor(COLOR_CARD);
		titleBg.setStroke(1, COLOR_BORDER);
		terminalTitle.setBackground(titleBg);

		FrameLayout.LayoutParams titleParams = new FrameLayout.LayoutParams(
				FrameLayout.LayoutParams.WRAP_CONTENT,
				FrameLayout.LayoutParams.WRAP_CONTENT
		);
		titleParams.setMargins(dpToPx(8), dpToPx(8), 0, 0);
		terminalTitle.setLayoutParams(titleParams);
		terminalContainer.addView(terminalTitle);

		// 终端滚动区域（与主页面一致）
		final ScrollView terminalScrollView = new ScrollView(this);
		FrameLayout.LayoutParams scrollParams = new FrameLayout.LayoutParams(
				FrameLayout.LayoutParams.MATCH_PARENT,
				FrameLayout.LayoutParams.MATCH_PARENT
		);
		scrollParams.setMargins(0, dpToPx(35), 0, 0);
		terminalScrollView.setLayoutParams(scrollParams);
		terminalScrollView.setVerticalScrollBarEnabled(true);
		terminalScrollView.setScrollbarFadingEnabled(false);

		final LinearLayout terminalContentLayout = new LinearLayout(this);
		terminalContentLayout.setOrientation(LinearLayout.VERTICAL);
		terminalContentLayout.setLayoutParams(
				new ScrollView.LayoutParams(ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT)
		);

		// 结果文本显示区（与主页面 resultText 完全一致）
		final TextView transitionResultText = new TextView(this);
		transitionResultText.setTextColor(COLOR_TEXT_SECONDARY);
		transitionResultText.setTextSize(13);
		transitionResultText.setTypeface(terminalFont);
		transitionResultText.setSingleLine(false);
		transitionResultText.setGravity(Gravity.TOP | Gravity.START);
		transitionResultText.setPadding(dpToPx(16), dpToPx(20), dpToPx(16), dpToPx(16));
		transitionResultText.setLayoutParams(
				new LinearLayout.LayoutParams(
						LinearLayout.LayoutParams.MATCH_PARENT,
						LinearLayout.LayoutParams.WRAP_CONTENT
				)
		);

		terminalContentLayout.addView(transitionResultText);
		terminalScrollView.addView(terminalContentLayout);
		terminalContainer.addView(terminalScrollView);

		// 将终端添加到根容器
		rootContainer.addView(terminalContainer);
		if (contentView != null) {
			contentView.addView(rootContainer);
		}

		// 终端容器初始状态：缩小并透明，用于入场动画
		terminalContainer.setAlpha(0f);
		terminalContainer.setScaleX(0.8f);
		terminalContainer.setScaleY(0.8f);

		// 入场动画：终端窗口放大显现
		terminalContainer
				.animate()
				.alpha(1f)
				.scaleX(1f)
				.scaleY(1f)
				.setDuration(600)
				.setInterpolator(new DecelerateInterpolator())
				.withEndAction(
						new Runnable() {
							@Override
							public void run() {
								// 入场动画完成后开始打字
								startTransitionTyping(
										transitionResultText,
										terminalScrollView,
										terminalContainer,
										rootContainer
								);
							}
						}
				)
				.start();
	}

	private void startTransitionTyping(
			final TextView textView,
			final ScrollView scrollView,
			final FrameLayout terminalContainer,
			final FrameLayout rootContainer
	) {
		// 从so获取解密后的过渡动画文本
		final String realFlag = flagInput.getText().toString().trim();
		final String[] transitionLines = sub_117258(realFlag);

		if (transitionLines == null || transitionLines.length == 0) {
			textView.setText("> [ ERROR ] 检测到应用修改");
			textView.setTextColor(COLOR_ERROR);
			return;
		}

		// ===== 修复关键 =====
		textView.setSingleLine(false);
		textView.setHorizontallyScrolling(false);
		textView.setMaxLines(Integer.MAX_VALUE);
		textView.setVerticalScrollBarEnabled(false);

		final LinkedList<String> localTypeQueue = new LinkedList<String>();

		for (String line : transitionLines) {
			localTypeQueue.add(line);
		}

		final boolean[] cursorVisible = new boolean[] { true };
		final Runnable[] cursorBlinkRunnable = new Runnable[1];

		// 滚动到底部
		final Runnable scrollToBottomRunnable = new Runnable() {
			@Override
			public void run() {
				scrollView.fullScroll(View.FOCUS_DOWN);
			}
		};

		// 启动光标闪烁
		final Runnable startCursorBlink = new Runnable() {
			@Override
			public void run() {
				if (cursorBlinkRunnable[0] != null) {
					handler.removeCallbacks(cursorBlinkRunnable[0]);
				}

				cursorVisible[0] = true;

				cursorBlinkRunnable[0] = new Runnable() {
					@Override
					public void run() {
						String text = textView.getText().toString();

						if (cursorVisible[0]) {
							if (text.endsWith("_")) {
								text = text.substring(0, text.length() - 1);
							}
						} else {
							if (!text.endsWith("_")) {
								text = text + "_";
							}
						}

						textView.setText(text);

						// ===== 修复关键 =====
						textView.requestLayout();
						textView.invalidate();

						scrollView.post(scrollToBottomRunnable);

						cursorVisible[0] = !cursorVisible[0];

						handler.postDelayed(this, 500);
					}
				};

				handler.post(cursorBlinkRunnable[0]);
			}
		};

		// 停止光标闪烁
		final Runnable stopCursorBlink = new Runnable() {
			@Override
			public void run() {
				if (cursorBlinkRunnable[0] != null) {
					handler.removeCallbacks(cursorBlinkRunnable[0]);
					cursorBlinkRunnable[0] = null;
				}

				String text = textView.getText().toString();

				if (text.endsWith("_")) {
					text = text.substring(0, text.length() - 1);
				}

				textView.setText(text);

				// ===== 修复关键 =====
				textView.requestLayout();
				textView.invalidate();
			}
		};

		// 处理队列
		final Runnable[] processQueueRunnable = new Runnable[1];

		processQueueRunnable[0] = new Runnable() {
			@Override
			public void run() {
				if (localTypeQueue.isEmpty()) {
					startCursorBlink.run();

					handler.postDelayed(
							new Runnable() {
								@Override
								public void run() {
									stopCursorBlink.run();
									startTransitionGlitchEffect(terminalContainer, rootContainer);
								}
							},
							3500
					);

					return;
				}

				final String line = localTypeQueue.poll();

				final String startText = textView.getText().toString();

				final StringBuilder builder = new StringBuilder(startText);

				if (startText.length() > 0) {
					builder.append("\n");
				}

				final int[] index = new int[] { 0 };

				final Runnable typeRunnable = new Runnable() {
					@Override
					public void run() {
						if (index[0] < line.length()) {
							builder.append(line.charAt(index[0]));

							textView.setText(builder.toString());

							// ===== 修复关键 =====
							textView.requestLayout();
							textView.invalidate();

							scrollView.post(scrollToBottomRunnable);

							index[0]++;

							handler.postDelayed(this, 35);
						} else {
							glitchAnimation(textView);

							handler.postDelayed(
									new Runnable() {
										@Override
										public void run() {
											processQueueRunnable[0].run();
										}
									},
									400
							);
						}
					}
				};

				handler.postDelayed(typeRunnable, 10);
			}
		};

		processQueueRunnable[0].run();
	}

	private void startTransitionGlitchEffect(final FrameLayout terminalContainer, final FrameLayout rootContainer) {
		// 播放崩溃/故障音效
		playSFX(sfxAlarm);

		final long startTime = System.currentTimeMillis();
		final long duration = 2500; // 故障特效持续2.5秒

		// 创建故障色块层
		final View glitchOverlay = new View(this);
		glitchOverlay.setLayoutParams(
				new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
		);
		glitchOverlay.setBackgroundColor(Color.TRANSPARENT);
		rootContainer.addView(glitchOverlay);

		// 创建扫描线效果层
		final View scanlineOverlay = new View(this);
		scanlineOverlay.setLayoutParams(
				new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
		);
		scanlineOverlay.setBackgroundColor(Color.TRANSPARENT);
		rootContainer.addView(scanlineOverlay);

		// 创建颜色偏移覆盖层（用于模拟RGB分离效果）
		final View colorShiftOverlay = new View(this);
		colorShiftOverlay.setLayoutParams(
				new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
		);
		colorShiftOverlay.setBackgroundColor(Color.TRANSPARENT);
		rootContainer.addView(colorShiftOverlay);

		final Runnable glitchRunnable = new Runnable() {
			@Override
			public void run() {
				long elapsed = System.currentTimeMillis() - startTime;

				if (elapsed < duration) {
					float progress = (float) elapsed / duration;

					// 终端容器剧烈抖动
					float shakeIntensity = 20f * (1 - progress); // 逐渐减弱
					float offsetX = (random.nextFloat() - 0.5f) * 2 * shakeIntensity;
					float offsetY = (random.nextFloat() - 0.5f) * 2 * shakeIntensity;
					terminalContainer.setTranslationX(offsetX);
					terminalContainer.setTranslationY(offsetY);

					// 随机RGB色块闪烁
					if (random.nextFloat() < 0.4f) {
						int colorType = random.nextInt(5);
						int glitchColor;
						switch (colorType) {
							case 0:
								glitchColor = Color.argb(180, 255, 0, 0); // 红色
								break;
							case 1:
								glitchColor = Color.argb(180, 0, 255, 0); // 绿色
								break;
							case 2:
								glitchColor = Color.argb(180, 0, 0, 255); // 蓝色
								break;
							case 3:
								glitchColor = Color.argb(180, 255, 255, 0); // 黄色
								break;
							default:
								glitchColor = Color.argb(180, 255, 0, 255); // 紫色
								break;
						}
						glitchOverlay.setBackgroundColor(glitchColor);
					} else {
						glitchOverlay.setBackgroundColor(Color.TRANSPARENT);
					}

					// 扫描线效果
					if (random.nextFloat() < 0.3f) {
						int scanlineY = random.nextInt(rootContainer.getHeight());
						GradientDrawable scanlineDrawable = new GradientDrawable();
						scanlineDrawable.setColor(Color.argb(120, 255, 255, 255));
						scanlineOverlay.setBackground(scanlineDrawable);
						scanlineOverlay.setTranslationY(scanlineY);
					} else {
						scanlineOverlay.setBackgroundColor(Color.TRANSPARENT);
					}

					// 颜色偏移效果（使用覆盖层模拟RGB分离）
					if (random.nextFloat() < 0.25f) {
						int colorShift = random.nextInt(3);
						int shiftColor;
						if (colorShift == 0) {
							shiftColor = Color.argb(80, 255, 0, 0);
						} else if (colorShift == 1) {
							shiftColor = Color.argb(80, 0, 255, 0);
						} else {
							shiftColor = Color.argb(80, 0, 0, 255);
						}
						colorShiftOverlay.setBackgroundColor(shiftColor);
					} else {
						colorShiftOverlay.setBackgroundColor(Color.TRANSPARENT);
					}

					// 随机缩放扭曲
					if (random.nextFloat() < 0.2f) {
						float scaleX = 1.0f + (random.nextFloat() - 0.5f) * 0.1f;
						float scaleY = 1.0f + (random.nextFloat() - 0.5f) * 0.1f;
						terminalContainer.setScaleX(scaleX);
						terminalContainer.setScaleY(scaleY);
					}

					handler.postDelayed(this, 50);
				} else {
					// 故障特效结束，进入黑白线条阶段
					terminalContainer.setTranslationX(0);
					terminalContainer.setTranslationY(0);
					terminalContainer.setScaleX(1f);
					terminalContainer.setScaleY(1f);

					// 移除故障层
					rootContainer.removeView(glitchOverlay);
					rootContainer.removeView(scanlineOverlay);
					rootContainer.removeView(colorShiftOverlay);

					// 启动黑白线条收尾特效
					startBlackWhiteLineEffect(rootContainer);
				}
			}
		};

		handler.post(glitchRunnable);
	}

	// ==================== 新增：黑白线条收尾特效 ====================

	private void startBlackWhiteLineEffect(final FrameLayout rootContainer) {
		// 创建黑白线条覆盖层
		final View bwOverlay = new View(this);
		bwOverlay.setLayoutParams(
				new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
		);
		bwOverlay.setBackgroundColor(Color.BLACK);
		rootContainer.addView(bwOverlay);

		// 创建白色线条容器层
		final FrameLayout lineContainer = new FrameLayout(this);
		lineContainer.setLayoutParams(
				new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
		);
		rootContainer.addView(lineContainer);

		final ArrayList<View> whiteLines = new ArrayList<View>();

		final long startTime = System.currentTimeMillis();
		final long lineDuration = 1500; // 线条特效持续1.5秒

		final Runnable lineRunnable = new Runnable() {
			@Override
			public void run() {
				long elapsed = System.currentTimeMillis() - startTime;

				if (elapsed < lineDuration) {
					float progress = (float) elapsed / lineDuration;

					// 随机生成白色水平线条
					if (random.nextFloat() < 0.3f) {
						View line = new View(MainActivity.this);
						int lineHeight = random.nextInt(4) + 1; // 1-4px高
						FrameLayout.LayoutParams lineParams = new FrameLayout.LayoutParams(
								FrameLayout.LayoutParams.MATCH_PARENT,
								lineHeight
						);
						int lineY = random.nextInt(rootContainer.getHeight());
						lineParams.setMargins(0, lineY, 0, 0);
						line.setLayoutParams(lineParams);
						line.setBackgroundColor(Color.WHITE);

						// 随机透明度
						int alpha = 100 + random.nextInt(156);
						line.setAlpha(alpha / 255f);

						whiteLines.add(line);
						lineContainer.addView(line);

						// 线条自动消失
						final View currentLine = line;
						handler.postDelayed(
								new Runnable() {
									@Override
									public void run() {
										if (currentLine.getParent() != null) {
											lineContainer.removeView(currentLine);
											whiteLines.remove(currentLine);
										}
									}
								},
								200 + random.nextInt(300)
						);
					}

					// 整体亮度闪烁
					float brightness = 0.5f + random.nextFloat() * 0.5f;
					bwOverlay.setAlpha(brightness);

					handler.postDelayed(this, 30);
				} else {
					// 清理所有线条
					for (int i = 0; i < whiteLines.size(); i++) {
						View line = whiteLines.get(i);
						if (line.getParent() != null) {
							lineContainer.removeView(line);
						}
					}
					whiteLines.clear();

					// 移除线条容器
					rootContainer.removeView(lineContainer);

					// 最终闪白
					bwOverlay.setBackgroundColor(Color.WHITE);
					bwOverlay.setAlpha(1f);

					// 闪白后快速切黑，然后进入最终页面
					handler.postDelayed(
							new Runnable() {
								@Override
								public void run() {
									bwOverlay.setBackgroundColor(Color.BLACK);
									bwOverlay.setAlpha(1f);

									handler.postDelayed(
											new Runnable() {
												@Override
												public void run() {
													// 移除所有视图，进入最终欢迎页面
													if (rootContainer.getParent() != null) {
														((ViewGroup) rootContainer.getParent()).removeView(rootContainer);
													}
													showFinalWelcome();
												}
											},
											300
									);
								}
							},
							150
					);
				}
			}
		};

		handler.post(lineRunnable);
	}

	// ==================== 修改：startSystemCrash 方法 ====================

	private void startSystemCrash() {
		setUILocked(true);
		final View rootView = getWindow().getDecorView().getRootView();
		playSFX(sfxAlarm);

		startIntenseCRTShake(rootView, 2000);

		handler.postDelayed(
				new Runnable() {
					@Override
					public void run() {
						rootView.setBackgroundColor(Color.BLACK);
						hideAllUI();

						handler.postDelayed(
								new Runnable() {
									@Override
									public void run() {
										startFlashSequence(
												rootView,
												3,
												new Runnable() {
													@Override
													public void run() {
														// 修改这里：闪屏结束后进入过渡终端页面
														showTransitionTerminal();
													}
												}
										);
									}
								},
								500
						);
					}
				},
				2200
		);
	}

	private void startIntenseCRTShake(final View view, final long duration) {
		final long startTime = System.currentTimeMillis();
		final Runnable shakeRunnable = new Runnable() {
			@Override
			public void run() {
				if (System.currentTimeMillis() - startTime < duration) {
					float offsetX = (random.nextFloat() - 0.5f) * 0.08f;
					float offsetY = (random.nextFloat() - 0.5f) * 0.04f;
					view.setTranslationX(offsetX * view.getWidth());
					view.setTranslationY(offsetY * view.getHeight());

					int r = random.nextInt(50);
					int g = random.nextInt(100);
					view.setBackgroundColor(Color.rgb(r, g, 0));
					view.setAlpha(0.3f + random.nextFloat() * 0.7f);

					handler.postDelayed(this, 30);
				} else {
					view.setTranslationX(0);
					view.setTranslationY(0);
					view.setAlpha(1f);
				}
			}
		};
		handler.post(shakeRunnable);
	}

	private void hideAllUI() {
		ViewGroup contentView = (ViewGroup) getWindow().getDecorView().findViewById(android.R.id.content);
		if (contentView != null) {
			for (int i = 0; i < contentView.getChildCount(); i++) {
				contentView.getChildAt(i).setVisibility(View.GONE);
			}
		}
	}

	private void startFlashSequence(final View view, final int count, final Runnable onComplete) {
		if (count <= 0) {
			view.setBackgroundColor(Color.BLACK);
			if (onComplete != null) {
				onComplete.run();
			}
			return;
		}

		view.setBackgroundColor(Color.WHITE);
		handler.postDelayed(
				new Runnable() {
					@Override
					public void run() {
						view.setBackgroundColor(Color.BLACK);
						handler.postDelayed(
								new Runnable() {
									@Override
									public void run() {
										startFlashSequence(view, count - 1, onComplete);
									}
								},
								150
						);
					}
				},
				150
		);
	}

	private void showFinalWelcome() {
		final FrameLayout decorView = (FrameLayout) getWindow().getDecorView();
		final ViewGroup contentView = decorView.findViewById(android.R.id.content);

		if (contentView != null) {
			contentView.removeAllViews();
			contentView.setBackgroundColor(Color.BLACK);
		}
		decorView.setBackgroundColor(Color.BLACK);

		// 主容器
		LinearLayout container = new LinearLayout(this);
		container.setOrientation(LinearLayout.VERTICAL);
		container.setGravity(Gravity.CENTER);

		FrameLayout.LayoutParams containerParams = new FrameLayout.LayoutParams(
				FrameLayout.LayoutParams.MATCH_PARENT,
				FrameLayout.LayoutParams.MATCH_PARENT
		);
		container.setLayoutParams(containerParams);

		// 欢迎文字
		final TextView welcomeText = new TextView(this);
		welcomeText.setTextColor(COLOR_SUCCESS);
		welcomeText.setTextSize(24);
		welcomeText.setTypeface(terminalFont);
		welcomeText.setGravity(Gravity.CENTER);
		welcomeText.setLetterSpacing(0.2f);
		container.addView(welcomeText);

		// 按钮容器
		finalButtonContainer = new LinearLayout(this);
		finalButtonContainer.setOrientation(LinearLayout.VERTICAL);
		finalButtonContainer.setGravity(Gravity.CENTER);
		LinearLayout.LayoutParams btnContainerParams = new LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.WRAP_CONTENT,
				LinearLayout.LayoutParams.WRAP_CONTENT
		);
		btnContainerParams.setMargins(0, 80, 0, 0);
		finalButtonContainer.setLayoutParams(btnContainerParams);
		finalButtonContainer.setAlpha(0f);

		// 结局按钮
		Button storyBtn = new Button(this);
		storyBtn.setText("[ 尾声 ]");
		storyBtn.setTypeface(terminalFont);
		storyBtn.setTextColor(Color.BLACK);
		storyBtn.setTextSize(14);
		storyBtn.setAllCaps(false);
		GradientDrawable storyDrawable = new GradientDrawable();
		storyDrawable.setCornerRadius(0);
		storyDrawable.setColor(COLOR_SUCCESS);
		storyBtn.setBackground(storyDrawable);
		storyBtn.setPadding(40, 20, 40, 20);
		LinearLayout.LayoutParams storyParams = new LinearLayout.LayoutParams(dpToPx(260), dpToPx(52));
		storyBtn.setLayoutParams(storyParams);

		// 退出按钮
		Button exitBtn = new Button(this);
		exitBtn.setText("[ 退出 ]");
		exitBtn.setTypeface(terminalFont);
		exitBtn.setTextColor(COLOR_SUCCESS);
		exitBtn.setTextSize(14);
		exitBtn.setAllCaps(false);
		GradientDrawable exitDrawable = new GradientDrawable();
		exitDrawable.setCornerRadius(0);
		exitDrawable.setColor(Color.TRANSPARENT);
		exitDrawable.setStroke(2, COLOR_SUCCESS);
		exitBtn.setBackground(exitDrawable);
		exitBtn.setPadding(40, 20, 40, 20);
		LinearLayout.LayoutParams exitParams = new LinearLayout.LayoutParams(dpToPx(260), dpToPx(52));
		exitParams.setMargins(0, 25, 0, 0);
		exitBtn.setLayoutParams(exitParams);

		finalButtonContainer.addView(storyBtn);
		finalButtonContainer.addView(exitBtn);
		container.addView(finalButtonContainer);

		if (contentView != null) {
			contentView.addView(container);
		}

		// 从so获取解密后的Welcome文本 (需要真flag)
		final String realFlag = flagInput.getText().toString().trim();
		final String message = sub_730699(realFlag);

		if (message == null || message.isEmpty()) {
			welcomeText.setText("> [ ERROR ] 检测到应用修改");
			welcomeText.setTextColor(COLOR_ERROR);
			return;
		}

		final int[] index = { 0 };
		welcomeText.setText("");

		final Runnable typeRunnable = new Runnable() {
			@Override
			public void run() {
				if (index[0] < message.length()) {
					welcomeText.setText(message.substring(0, index[0] + 1));
					playSFX(sfxTyping);
					index[0]++;
					int delay = 80 + random.nextInt(120);
					handler.postDelayed(this, delay);
				} else {
					if (soundPool != null) {
						soundPool.autoPause();
					}
					handler.postDelayed(
							new Runnable() {
								@Override
								public void run() {
									if (bgmPlayer != null) {
										bgmPlayer.seekTo(0);
										bgmPlayer.start();
									}
									showFinalButtons();
								}
							},
							2000
					);
					// 传递从so获取的欢迎文本给呼吸效果
					startBreathingEffect(welcomeText, message);
				}
			}
		};

		handler.postDelayed(typeRunnable, 500);

		storyBtn.setOnClickListener(
				new View.OnClickListener() {
					@Override
					public void onClick(View v) {
						showStoryEndingDialog();
					}
				}
		);

		exitBtn.setOnClickListener(
				new View.OnClickListener() {
					@Override
					public void onClick(View v) {
						finishAffinity();
					}
				}
		);
	}

	private void showFinalButtons() {
		if (finalButtonContainer == null) return;

		finalButtonContainer.animate().alpha(1f).setDuration(1200).start();
	}

	private void startBreathingEffect(final TextView view, final String welcomeText) {
		final Runnable breatheRunnable = new Runnable() {
			boolean increasing = false;
			float alpha = 1.0f;
			boolean cursorVisible = true;
			long lastBlinkTime = 0;

			@Override
			public void run() {
				// 呼吸效果
				if (increasing) {
					alpha += 0.01f;
					if (alpha >= 1.0f) {
						alpha = 1.0f;
						increasing = false;
					}
				} else {
					alpha -= 0.01f;
					if (alpha <= 0.45f) {
						alpha = 0.45f;
						increasing = true;
					}
				}

				long now = System.currentTimeMillis();

				// 每700ms闪烁一次
				if (now - lastBlinkTime > 700) {
					cursorVisible = !cursorVisible;
					lastBlinkTime = now;
				}

				// 从so获取的欢迎文本（去掉末尾光标占位符，只保留纯文本）
				String baseText = welcomeText;
				if (baseText.endsWith("_")) {
					baseText = baseText.substring(0, baseText.length() - 1);
				}

				String displayText = cursorVisible ? baseText + "_" : baseText + " ";

				SpannableString spannable = new SpannableString(displayText);

				int alphaInt = (int) (alpha * 255);

				int color = Color.argb(
						alphaInt,
						Color.red(COLOR_SUCCESS),
						Color.green(COLOR_SUCCESS),
						Color.blue(COLOR_SUCCESS)
				);

				ForegroundColorSpan colorSpan = new ForegroundColorSpan(color);

				spannable.setSpan(colorSpan, 0, displayText.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);

				view.setText(spannable);

				handler.postDelayed(this, 50);
			}
		};

		handler.postDelayed(breatheRunnable, 100);
	}

	private void showStoryEndingDialog() {
		FrameLayout dialogRoot = new FrameLayout(this);
		dialogRoot.setBackgroundColor(Color.parseColor("#CC000000"));

		LinearLayout dialogCard = new LinearLayout(this);
		dialogCard.setOrientation(LinearLayout.VERTICAL);
		dialogCard.setPadding(40, 40, 40, 40);

		GradientDrawable cardBorder = new GradientDrawable();
		cardBorder.setCornerRadius(0);
		cardBorder.setColor(COLOR_CARD);
		cardBorder.setStroke(2, COLOR_SUCCESS);
		dialogCard.setBackground(cardBorder);

		FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(
				FrameLayout.LayoutParams.MATCH_PARENT,
				FrameLayout.LayoutParams.WRAP_CONTENT
		);
		cardParams.setMargins(40, 80, 40, 80);
		cardParams.gravity = Gravity.CENTER;
		dialogCard.setLayoutParams(cardParams);

		// 标题（固定，不滚动）
		TextView dialogTitle = new TextView(this);
		dialogTitle.setText("> 尾声");
		dialogTitle.setTextColor(COLOR_SUCCESS);
		dialogTitle.setTextSize(18);
		dialogTitle.setTypeface(terminalFont);
		dialogTitle.setLetterSpacing(0.1f);
		dialogTitle.setGravity(Gravity.CENTER);
		dialogTitle.setPadding(0, 0, 0, 25);
		dialogCard.addView(dialogTitle);

		// 分割线（固定）
		View divider = new View(this);
		divider.setBackgroundColor(COLOR_BORDER);
		divider.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
		dialogCard.addView(divider);

		// 中间内容区域 - 使用 ScrollView 包裹，可滚动
		ScrollView contentScrollView = new ScrollView(this);
		LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.MATCH_PARENT,
				0,
				1.0f
		);
		scrollParams.setMargins(0, 0, 0, 0);
		contentScrollView.setLayoutParams(scrollParams);
		contentScrollView.setVerticalScrollBarEnabled(true);
		contentScrollView.setScrollbarFadingEnabled(false);

		TextView dialogContent = new TextView(this);

		// 从so获取解密后的故事文本 (需要真flag)
		final String realFlag = flagInput.getText().toString().trim();
		String storyText = sub_168217(realFlag);

		if (storyText == null || storyText.isEmpty()) {
			storyText = "> [ ERROR ] 检测到应用修改\n\n安全校验失败，无法加载故事内容。";
			dialogContent.setTextColor(COLOR_ERROR);
		} else {
			dialogContent.setTextColor(COLOR_TEXT_PRIMARY);
		}

		dialogContent.setText(storyText);
		dialogContent.setTextSize(13);
		dialogContent.setTypeface(terminalFont);
		dialogContent.setLineSpacing(0, 1.3f);
		dialogContent.setPadding(0, 20, 0, 20);

		contentScrollView.addView(dialogContent);
		dialogCard.addView(contentScrollView);

		// 分割线（固定）
		View divider2 = new View(this);
		divider2.setBackgroundColor(COLOR_BORDER);
		divider2.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
		dialogCard.addView(divider2);

		// 关闭按钮（固定，不滚动）
		Button closeBtn = new Button(this);
		closeBtn.setText("[ 关闭 ]");
		closeBtn.setTypeface(terminalFont);
		closeBtn.setTextColor(Color.BLACK);
		closeBtn.setTextSize(14);
		closeBtn.setAllCaps(false);
		GradientDrawable closeDrawable = new GradientDrawable();
		closeDrawable.setCornerRadius(0);
		closeDrawable.setColor(COLOR_SUCCESS);
		closeBtn.setBackground(closeDrawable);
		closeBtn.setPadding(30, 20, 30, 20);

		LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(
				LinearLayout.LayoutParams.MATCH_PARENT,
				100
		);
		closeParams.setMargins(0, 25, 0, 0);
		closeBtn.setLayoutParams(closeParams);

		dialogCard.addView(closeBtn);
		dialogRoot.addView(dialogCard);

		final Dialog dialog = new Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
		dialog
				.getWindow()
				.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
		dialog.setContentView(dialogRoot);
		dialog.setCancelable(true);

		closeBtn.setOnClickListener(
				new View.OnClickListener() {
					@Override
					public void onClick(View v) {
						dialog.dismiss();
					}
				}
		);

		dialogRoot.setOnClickListener(
				new View.OnClickListener() {
					@Override
					public void onClick(View v) {
						dialog.dismiss();
					}
				}
		);

		dialogCard.setAlpha(0f);
		dialogCard.setScaleX(0.9f);
		dialogCard.setScaleY(0.9f);
		dialogCard.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).start();

		Window dialogWindow = dialog.getWindow();

		if (dialogWindow != null) {
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
				dialogWindow.setDecorFitsSystemWindows(false);
			}

			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
				WindowManager.LayoutParams lp = dialogWindow.getAttributes();

				lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;

				dialogWindow.setAttributes(lp);
			}

			View decorView = dialogWindow.getDecorView();

			decorView.setSystemUiVisibility(
					View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
							View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
							View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
							View.SYSTEM_UI_FLAG_FULLSCREEN |
							View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
							View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
			);

			dialogWindow.setStatusBarColor(Color.TRANSPARENT);
		}

		dialog.show();
	}

	private void typeLine(final String line) {
		final int[] index = { 0 };
		final String startText = resultText.getText().toString();
		final StringBuilder builder = new StringBuilder(startText);
		if (startText.length() > 0) {
			builder.append("\n");
		}

		handler.postDelayed(
				new Runnable() {
					@Override
					public void run() {
						if (index[0] < line.length()) {
							stopCursorBlink();
							builder.append(line.charAt(index[0]));
							resultText.setText(builder.toString());
							scrollToBottom();
							index[0]++;
							startCursorBlink();
							handler.postDelayed(this, 35);
						} else {
							glitchAnimation(resultText);
							updateCursor();
						}
					}
				},
				10
		);
	}

	private void appendTerminalLine(String text) {
		String current = resultText.getText().toString();
		current += "\n" + text;
		resultText.setText(current);
		scrollToBottom();
		glitchAnimation(resultText);
	}

	private void terminalPrint(String text) {
		resultText.setText(text);
		scrollToBottom();
		glitchAnimation(resultText);
	}

	private void startCRTAnimation(final View view) {
		handler.postDelayed(
				new Runnable() {
					@Override
					public void run() {
						float alpha = 0.92f + random.nextFloat() * 0.08f;
						view.setAlpha(alpha);
						handler.postDelayed(this, 80 + random.nextInt(120));
					}
				},
				100
		);
	}

	private void glitchAnimation(final View view) {
		TranslateAnimation glitch = new TranslateAnimation(
				Animation.RELATIVE_TO_SELF,
				-0.01f,
				Animation.RELATIVE_TO_SELF,
				0.01f,
				Animation.RELATIVE_TO_SELF,
				0,
				Animation.RELATIVE_TO_SELF,
				0
		);
		glitch.setDuration(40);
		glitch.setRepeatCount(3);
		glitch.setRepeatMode(Animation.REVERSE);
		glitch.setInterpolator(new CycleInterpolator(3));

		AlphaAnimation flicker = new AlphaAnimation(0.4f, 1f);
		flicker.setDuration(60);
		flicker.setRepeatCount(2);
		flicker.setRepeatMode(Animation.REVERSE);

		AnimationSet set = new AnimationSet(true);
		set.addAnimation(glitch);
		set.addAnimation(flicker);
		view.startAnimation(set);
	}

	private void updateInputBorder(boolean active) {
		GradientDrawable drawable = new GradientDrawable();
		drawable.setCornerRadius(0);
		drawable.setColor(COLOR_CARD);
		drawable.setStroke(2, active ? COLOR_BORDER_ACTIVE : COLOR_BORDER);
		inputBg.setBackground(drawable);
	}

	private void updateStatusIndicator(boolean active) {
		GradientDrawable drawable = new GradientDrawable();
		drawable.setShape(GradientDrawable.OVAL);
		drawable.setColor(active ? COLOR_STATUS_ACTIVE : COLOR_STATUS_IDLE);
		statusDot.setBackground(drawable);
	}

	private void updateTerminalBorder(int state) {
		GradientDrawable drawable = new GradientDrawable();
		drawable.setCornerRadius(0);
		drawable.setColor(Color.TRANSPARENT);
		int color = COLOR_BORDER;
		switch (state) {
			case 1:
				color = COLOR_BORDER_ACTIVE;
				break;
			case 2:
				color = COLOR_SUCCESS;
				break;
			case 3:
				color = COLOR_ERROR;
				break;
			case 4:
				color = COLOR_FAKE_FLAG;
				break;
			default:
				color = COLOR_BORDER;
				break;
		}
		drawable.setStroke(2, color);
		if (terminalBorderBg != null) {
			terminalBorderBg.setBackground(drawable);
		}
	}

	private void showResult(String text, boolean success) {
		stopCursorBlink();
		resultText.setText(text);
		resultText.setTextColor(success ? COLOR_SUCCESS : COLOR_ERROR);
		scrollToBottom();
		glitchAnimation(resultText);
		updateTerminalBorder(success ? 2 : 3);
		updateCursor();
		if (success) {
			playSFX(sfxSuccess);
		} else {
			playSFX(sfxError);
		}
	}

	private void shakeAnimation(View view) {
		TranslateAnimation shake = new TranslateAnimation(
				Animation.RELATIVE_TO_SELF,
				-0.02f,
				Animation.RELATIVE_TO_SELF,
				0.02f,
				Animation.RELATIVE_TO_SELF,
				0,
				Animation.RELATIVE_TO_SELF,
				0
		);
		shake.setDuration(40);
		shake.setRepeatCount(5);
		shake.setRepeatMode(Animation.REVERSE);
		view.startAnimation(shake);
	}

	private void successAnimation() {
		GradientDrawable successBg = new GradientDrawable();
		successBg.setCornerRadius(0);
		successBg.setColor(COLOR_SUCCESS);
		verifyBtn.setBackground(successBg);
		verifyBtn.setTextColor(Color.BLACK);
		verifyBtn.setText("[ 已获取最高权限 ]");

		GradientDrawable inputDrawable = new GradientDrawable();
		inputDrawable.setCornerRadius(0);
		inputDrawable.setColor(COLOR_CARD);
		inputDrawable.setStroke(2, COLOR_SUCCESS);
		inputBg.setBackground(inputDrawable);

		glitchAnimation(verifyBtn);
		glitchAnimation(titleText);
		playSFX(sfxSuccess);
		updateTerminalBorder(2);

		if (bgmPlayer != null && bgmPlayer.isPlaying()) {
			bgmPlayer.pause();
		}
	}

	private void hideKeyboard() {
		InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
		if (imm != null && getCurrentFocus() != null) {
			imm.hideSoftInputFromWindow(getCurrentFocus().getWindowToken(), 0);
		}
	}

	private void hapticSuccess() {
		if (vibrator == null || !vibrator.hasVibrator()) {
			return;
		}
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			vibrator.vibrate(VibrationEffect.createWaveform(new long[] { 0, 40, 80, 40 }, -1));
		} else {
			vibrator.vibrate(new long[] { 0, 40, 80, 40 }, -1);
		}
	}

	private void hapticError() {
		if (vibrator == null || !vibrator.hasVibrator()) {
			return;
		}
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			vibrator.vibrate(VibrationEffect.createWaveform(new long[] { 0, 30, 50, 30 }, -1));
		} else {
			vibrator.vibrate(new long[] { 0, 30, 50, 30 }, -1);
		}
	}

	private void setUILocked(boolean locked) {
		uiLocked = locked;

		if (flagInput != null) {
			flagInput.setEnabled(!locked);
			flagInput.setFocusable(!locked);
			flagInput.setFocusableInTouchMode(!locked);
			flagInput.setClickable(!locked);
			flagInput.setLongClickable(!locked);
			flagInput.setCursorVisible(!locked);

			if (locked) {
				flagInput.clearFocus();
			}
		}

		if (verifyBtn != null) {
			verifyBtn.setEnabled(!locked);
			verifyBtn.setClickable(!locked);

			verifyBtn.setAlpha(locked ? 0.5f : 1.0f);
		}

		// 锁定时隐藏键盘
		if (locked) {
			hideKeyboard();
		}
	}

	private int dpToPx(int dp) {
		return (int) (dp * getResources().getDisplayMetrics().density);
	}

	private void showCustomToast(String msg) {
		Toast toast = createCustomToast(msg, Toast.LENGTH_SHORT);
		if (toast != null) {
			toast.show();
		} else {
			// 降级为系统默认 Toast
			Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_SHORT).show();
		}
	}

	private void showCustomToastLong(String msg) {
		Toast toast = createCustomToast(msg, Toast.LENGTH_LONG);
		if (toast != null) {
			toast.show();
		} else {
			Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_LONG).show();
		}
	}

	private Toast createCustomToast(final String msg, final int duration) {
		try {
			// 强制使用 Application Context，避免 Activity 窗口令牌问题
			final Context appContext = getApplicationContext();
			if (appContext == null) {
				return null;
			}

			// 创建容器布局
			LinearLayout container = new LinearLayout(appContext);
			container.setOrientation(LinearLayout.HORIZONTAL);
			container.setGravity(Gravity.CENTER);

			// 设置圆角背景（与终端主题协调，使用深绿色调）
			GradientDrawable bg = new GradientDrawable();
			bg.setColor(0xCC050505); // 半透明深色，与终端背景协调
			bg.setCornerRadius(dpToPx(22)); // 圆角 22dp
			bg.setStroke(1, COLOR_BORDER); // 添加细边框，与终端风格统一
			container.setBackgroundDrawable(bg);

			// 设置内边距
			int padding = dpToPx(18);
			int verticalPadding = dpToPx(14);
			container.setPadding(padding, verticalPadding, padding, verticalPadding);

			// 创建文字视图
			TextView textView = new TextView(appContext);
			textView.setText(msg);
			textView.setTextColor(COLOR_TEXT_PRIMARY); // 使用终端主色 #00FF66
			textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
			textView.setGravity(Gravity.CENTER);
			textView.setMaxWidth(dpToPx(280));
			textView.setTypeface(terminalFont); // 使用终端等宽字体

			// 添加到容器
			container.addView(textView);

			// 创建 Toast - 使用 Application Context
			Toast toast = new Toast(appContext);
			toast.setView(container);
			toast.setDuration(duration);
			toast.setGravity(Gravity.BOTTOM, 0, dpToPx(122));

			return toast;
		} catch (Exception e) {
			Log.e("DeepArchive", "创建自定义Toast失败: " + e.getMessage());
			return null;
		}
	}

	@Override
	protected void onDestroy() {
		super.onDestroy();
		stopCursorBlink();
		if (soundPool != null) {
			soundPool.release();
			soundPool = null;
		}
		if (bgmPlayer != null) {
			bgmPlayer.release();
			bgmPlayer = null;
		}
	}

	@Override
	public void onWindowFocusChanged(boolean hasFocus) {
		super.onWindowFocusChanged(hasFocus);
		if (hasFocus) {
			getWindow()
					.getDecorView()
					.setSystemUiVisibility(
							View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY |
									View.SYSTEM_UI_FLAG_FULLSCREEN |
									View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
									View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
									View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
									View.SYSTEM_UI_FLAG_LAYOUT_STABLE
					);
		}
	}

	// ==================== JNI native 方法 ====================

	public native boolean sub_321644(String input);

	public native String sub_393618();

	public native int sub_968096(String input);

	public native String sub_132918();

	public native byte[] sub_979970(byte[] data, String key);

	public native String[] sub_460339(String userFlag);

	public native String[] sub_400996(String userFlag);

	public native String sub_730699(String userFlag);

	public native String sub_168217(String userFlag);

	public native String[] sub_117258(String userFlag);

	static {
		System.loadLibrary("deeparchive");
	}
}

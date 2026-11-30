/*
 * Copyright (C) 2015 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.afwsamples.testdpc;

import android.Manifest;
import android.R.id;
import android.app.Fragment;
import android.app.FragmentManager;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.afwsamples.testdpc.common.DumpableActivity;
import com.afwsamples.testdpc.common.OnBackPressedHandler;
import com.afwsamples.testdpc.policy.PolicyManagementFragment;
import com.afwsamples.testdpc.search.PolicySearchFragment;
import java.io.FileDescriptor;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Arrays;

/** An entry activity that shows the app-lock screen before the policy management interface. */
public class PolicyManagementActivity extends DumpableActivity
    implements FragmentManager.OnBackStackChangedListener {

  private static final String TAG = PolicyManagementActivity.class.getSimpleName();
  private static final int MIN_PASSWORD_LENGTH = 6;

  private static final String CMD_LOCK_TASK_MODE = "lock-task-mode";
  private static final String LOCK_MODE_ACTION_START = "start";
  private static final String LOCK_MODE_ACTION_STATUS = "status";
  private static final String LOCK_MODE_ACTION_STOP = "stop";

  private boolean mLockTaskMode;
  private boolean mMainUiInitialized;
  private boolean mSetupMode;
  private boolean mChangePasswordMode;
  private EditText mPasswordField;
  private EditText mConfirmPasswordField;
  private EditText mCurrentPasswordField;
  private EditText mNewPasswordField;
  private EditText mNewConfirmPasswordField;
  private TextView mErrorText;

  @Override
  public void onCreate(Bundle savedInstanceState) {
    // When the process has restarted, authentication is false. Do not restore the policy
    // fragments behind the lock screen; after unlocking, start the main UI afresh.
    boolean authenticated = AppLockManager.isAuthenticated();
    super.onCreate(authenticated ? savedInstanceState : null);
    if (authenticated) {
      initializeMainUi(savedInstanceState);
    } else {
      showLockScreen();
    }
  }

  private void initializeMainUi(Bundle savedInstanceState) {
    if (mMainUiInitialized) {
      return;
    }
    AppLockManager.authenticate();
    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    setContentView(R.layout.activity_main);
    if (savedInstanceState == null) {
      getFragmentManager()
          .beginTransaction()
          .add(
              R.id.container, new PolicyManagementFragment(), PolicyManagementFragment.FRAGMENT_TAG)
          .commit();
    }
    getFragmentManager().addOnBackStackChangedListener(this);
    mMainUiInitialized = true;
  }

  private void showLockScreen() {
    mSetupMode = !AppLockManager.isConfigured(this);
    mChangePasswordMode = false;
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);

    LinearLayout content = createLockScreenContainer();
    mErrorText = new TextView(this);
    mErrorText.setTextColor(0xffb00020);
    mErrorText.setVisibility(View.GONE);

    if (mSetupMode) {
      addScreenTitle(content, "Set up app lock");
      addDescription(content, "Create a password to protect access to Test DPC.");
      mPasswordField = addPasswordField(content, "Password (at least 6 characters)");
      mConfirmPasswordField = addPasswordField(content, "Confirm password");
      content.addView(mErrorText, matchWrapParams());
      addButton(content, "Save password", this::submitInitialPassword);
    } else {
      addScreenTitle(content, "Test DPC is locked");
      addDescription(content, "Enter your password to continue.");
      mPasswordField = addPasswordField(content, "Password");
      content.addView(mErrorText, matchWrapParams());
      addButton(content, "Unlock", this::submitUnlock);
      addLink(content, "Change password", this::showChangePasswordScreen);
    }
  }

  private void showChangePasswordScreen() {
    mSetupMode = false;
    mChangePasswordMode = true;
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);

    LinearLayout content = createLockScreenContainer();
    addScreenTitle(content, "Change password");
    addDescription(content, "Verify your current password, then choose a new one.");
    mCurrentPasswordField = addPasswordField(content, "Current password");
    mNewPasswordField = addPasswordField(content, "New password (at least 6 characters)");
    mNewConfirmPasswordField = addPasswordField(content, "Confirm new password");
    mErrorText = new TextView(this);
    mErrorText.setTextColor(0xffb00020);
    mErrorText.setVisibility(View.GONE);
    content.addView(mErrorText, matchWrapParams());
    addButton(content, "Save new password", this::submitPasswordChange);
    addLink(content, "Cancel", this::showLockScreen);
  }

  private LinearLayout createLockScreenContainer() {
    ScrollView scrollView = new ScrollView(this);
    scrollView.setFillViewport(true);
    LinearLayout content = new LinearLayout(this);
    content.setOrientation(LinearLayout.VERTICAL);
    content.setGravity(Gravity.CENTER_HORIZONTAL);
    int padding = dp(24);
    content.setPadding(padding, padding, padding, padding);
    scrollView.addView(content, new ScrollView.LayoutParams(
        ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
    setContentView(scrollView);
    return content;
  }

  private void addScreenTitle(LinearLayout content, String title) {
    TextView text = new TextView(this);
    text.setText(title);
    text.setTextSize(24);
    text.setGravity(Gravity.CENTER);
    content.addView(text, matchWrapParams());
    content.addView(spacer(dp(20)));
  }

  private void addDescription(LinearLayout content, String description) {
    TextView text = new TextView(this);
    text.setText(description);
    text.setGravity(Gravity.CENTER);
    content.addView(text, matchWrapParams());
    content.addView(spacer(dp(16)));
  }

  private EditText addPasswordField(LinearLayout content, String hint) {
    EditText field = new EditText(this);
    field.setHint(hint);
    field.setSingleLine(true);
    field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
    content.addView(field, matchWrapParams());
    content.addView(spacer(dp(8)));
    return field;
  }

  private void addButton(LinearLayout content, String label, Runnable action) {
    Button button = new Button(this);
    button.setText(label);
    button.setOnClickListener(view -> action.run());
    content.addView(button, matchWrapParams());
    content.addView(spacer(dp(8)));
  }

  private void addLink(LinearLayout content, String label, Runnable action) {
    TextView link = new TextView(this);
    link.setText(label);
    link.setGravity(Gravity.CENTER);
    link.setPadding(0, dp(12), 0, dp(12));
    link.setClickable(true);
    link.setFocusable(true);
    link.setOnClickListener(view -> action.run());
    content.addView(link, matchWrapParams());
  }

  private View spacer(int height) {
    View view = new View(this);
    view.setLayoutParams(new LinearLayout.LayoutParams(1, height));
    return view;
  }

  private LinearLayout.LayoutParams matchWrapParams() {
    return new LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
  }

  private int dp(int value) {
    return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
  }

  private void submitInitialPassword() {
    char[] password = passwordFrom(mPasswordField);
    char[] confirmation = passwordFrom(mConfirmPasswordField);
    if (!isValidPassword(password)) {
      showError("Password must be at least 6 characters long.");
      clearFields(mPasswordField, mConfirmPasswordField);
      wipe(password, confirmation);
      return;
    }
    if (!Arrays.equals(password, confirmation)) {
      showError("The passwords do not match.");
      clearFields(mPasswordField, mConfirmPasswordField);
      wipe(password, confirmation);
      return;
    }

    try {
      AppLockManager.setInitialPassword(this, password);
      clearFields(mPasswordField, mConfirmPasswordField);
      wipe(password, confirmation);
      initializeMainUi(null);
    } catch (IOException e) {
      showError(e.getMessage() == null ? "Unable to save password." : e.getMessage());
      clearFields(mPasswordField, mConfirmPasswordField);
      wipe(password, confirmation);
    }
  }

  private void submitUnlock() {
    char[] password = passwordFrom(mPasswordField);
    try {
      if (AppLockManager.verifyPassword(this, password)) {
        AppLockManager.authenticate();
        clearFields(mPasswordField);
        wipe(password);
        initializeMainUi(null);
      } else {
        showError("Incorrect password.");
        clearFields(mPasswordField);
        wipe(password);
      }
    } catch (IOException e) {
      showError(e.getMessage() == null ? "Unable to verify password." : e.getMessage());
      clearFields(mPasswordField);
      wipe(password);
    }
  }

  private void submitPasswordChange() {
    char[] current = passwordFrom(mCurrentPasswordField);
    char[] newPassword = passwordFrom(mNewPasswordField);
    char[] confirmation = passwordFrom(mNewConfirmPasswordField);
    if (!isValidPassword(newPassword)) {
      showError("New password must be at least 6 characters long.");
      clearFields(mCurrentPasswordField, mNewPasswordField, mNewConfirmPasswordField);
      wipe(current, newPassword, confirmation);
      return;
    }
    if (!Arrays.equals(newPassword, confirmation)) {
      showError("The new passwords do not match.");
      clearFields(mCurrentPasswordField, mNewPasswordField, mNewConfirmPasswordField);
      wipe(current, newPassword, confirmation);
      return;
    }

    try {
      AppLockManager.changePassword(this, current, newPassword);
      clearFields(mCurrentPasswordField, mNewPasswordField, mNewConfirmPasswordField);
      wipe(current, newPassword, confirmation);
      initializeMainUi(null);
    } catch (IOException e) {
      showError(e.getMessage() == null ? "Unable to change password." : e.getMessage());
      clearFields(mCurrentPasswordField, mNewPasswordField, mNewConfirmPasswordField);
      wipe(current, newPassword, confirmation);
    }
  }

  private char[] passwordFrom(EditText field) {
    return field.getText().toString().toCharArray();
  }

  private boolean isValidPassword(char[] password) {
    return password.length >= MIN_PASSWORD_LENGTH;
  }

  private void clearFields(EditText... fields) {
    for (EditText field : fields) {
      if (field != null) {
        field.setText("");
      }
    }
  }

  private void wipe(char[]... values) {
    for (char[] value : values) {
      Arrays.fill(value, '\0');
    }
  }

  private void showError(String message) {
    if (mErrorText != null) {
      mErrorText.setText(message);
      mErrorText.setVisibility(View.VISIBLE);
    }
  }

  @Override
  public boolean onCreateOptionsMenu(Menu menu) {
    if (!mMainUiInitialized) {
      return false;
    }
    getMenuInflater().inflate(R.menu.policy_management_menu, menu);
    return true;
  }

  @Override
  public boolean onMenuItemSelected(int featureId, MenuItem item) {
    if (!mMainUiInitialized) {
      return false;
    }
    int itemId = item.getItemId();
    if (itemId == R.id.action_show_search) {
      getFragmentManager()
          .beginTransaction()
          .replace(R.id.container, PolicySearchFragment.newInstance())
          .addToBackStack("search")
          .commit();
    } else if (itemId == id.home) {
      getFragmentManager().popBackStack();
    }
    return false;
  }

  @Override
  protected void onResume() {
    super.onResume();
    if (!mMainUiInitialized || !AppLockManager.isAuthenticated()) {
      return;
    }

    String lockModeCommand = getIntent().getStringExtra(CMD_LOCK_TASK_MODE);
    if (lockModeCommand != null) {
      setLockTaskMode(lockModeCommand);
    }
    askNotificationPermission();
  }

  @Override
  public void onBackStackChanged() {
    if (mMainUiInitialized) {
      // Show the up button in actionbar if back stack has any entry.
      getActionBar().setDisplayHomeAsUpEnabled(getFragmentManager().getBackStackEntryCount() > 0);
    }
  }

  @Override
  public void onBackPressed() {
    if (!mMainUiInitialized || !AppLockManager.isAuthenticated()) {
      if (mChangePasswordMode) {
        showLockScreen();
      } else {
        finish();
      }
      return;
    }
    Fragment currFragment = getFragmentManager().findFragmentById(R.id.container);
    boolean onBackPressHandled = false;
    if (currFragment != null && currFragment instanceof OnBackPressedHandler) {
      onBackPressHandled = ((OnBackPressedHandler) currFragment).onBackPressed();
    }
    if (!onBackPressHandled) {
      super.onBackPressed();
    }
  }

  @Override
  public void onDestroy() {
    if (mMainUiInitialized) {
      getFragmentManager().removeOnBackStackChangedListener(this);
    }
    super.onDestroy();
  }

  @Override
  public void dump(String prefix, FileDescriptor fd, PrintWriter pw, String[] args) {
    if (args != null && args.length > 0 && args[0].equals(CMD_LOCK_TASK_MODE)) {
      String action = args.length == 1 ? LOCK_MODE_ACTION_STATUS : args[1];
      switch (action) {
        case LOCK_MODE_ACTION_START:
          pw.println("Starting lock-task mode");
          startLockTaskMode();
          break;
        case LOCK_MODE_ACTION_STOP:
          pw.println("Stopping lock-task mode");
          stopLockTaskMode();
          break;
        case LOCK_MODE_ACTION_STATUS:
          dumpLockModeStatus(pw);
          break;
        default:
          pw.printf("Invalid lock-task mode action: %s\n", action);
      }
      return;
    }
    pw.print(prefix);
    dumpLockModeStatus(pw);

    super.dump(prefix, fd, pw, args);
  }

  private void startLockTaskMode() {
    if (mLockTaskMode) Log.w(TAG, "startLockTaskMode(): mLockTaskMode already true");
    mLockTaskMode = true;

    Log.i(TAG, "startLockTaskMode(): calling Activity.startLockTask()");
    startLockTask();
  }

  private void stopLockTaskMode() {
    if (!mLockTaskMode) Log.w(TAG, "startLockTaskMode(): mLockTaskMode already false");
    mLockTaskMode = false;

    Log.i(TAG, "stopLockTaskMode(): calling Activity.stopLockTask()");
    stopLockTask();
  }

  private void dumpLockModeStatus(PrintWriter pw) {
    pw.printf("lock-task mode: %b\n", mLockTaskMode);
  }

  private void setLockTaskMode(String action) {
    switch (action) {
      case LOCK_MODE_ACTION_START:
        startLockTaskMode();
        break;
      case LOCK_MODE_ACTION_STOP:
        stopLockTaskMode();
        break;
      case LOCK_MODE_ACTION_STATUS:
        Log.d(TAG, "lock-task mode status: " + mLockTaskMode);
        break;
      default:
        Log.e(TAG, "invalid lock-task action: " + action);
    }
  }

  private void askNotificationPermission() {
    // This is only necessary for API level >= 33 (TIRAMISU)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
          == PackageManager.PERMISSION_GRANTED) {
        Log.d(TAG, "Notification permission granted");
      } else {
        Log.e(TAG, "Notification permission missing");
        // Directly ask for the permission
        ActivityCompat.requestPermissions(
            this, new String[] {Manifest.permission.POST_NOTIFICATIONS}, 101);
      }
    }
  }
}

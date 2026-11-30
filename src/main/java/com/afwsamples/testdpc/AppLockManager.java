/*
 * Copyright (C) 2026 The Android Open Source Project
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


import android.content.Context;
import android.util.AtomicFile;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Handles the credentials and process-local authentication state for the Test DPC app lock. */
final class AppLockManager {
  private static final int FORMAT_VERSION = 1;
  private static final int SALT_LENGTH_BYTES = 16;
  private static final int HASH_LENGTH_BYTES = 32;
  private static final int PBKDF2_ITERATIONS = 100000;
  private static final String CREDENTIAL_FILE = "testdpc_app_lock";

  // This flag intentionally lives only in process memory. A process restart relocks the app.
  private static boolean authenticated;

  private AppLockManager() {}

  static boolean isAuthenticated() {
    return authenticated;
  }

  static boolean isConfigured(Context context) {
    File baseFile = credentialFile(context).getBaseFile();
    // AtomicFile may retain a backup if the previous write was interrupted.
    return baseFile.exists() || new File(baseFile.getPath() + ".bak").exists();
  }

  static void setInitialPassword(Context context, char[] password) throws IOException {
    if (isConfigured(context)) {
      throw new IOException("A password has already been configured.");
    }
    writeCredentials(context, password);
    authenticated = true;
  }

  static boolean verifyPassword(Context context, char[] password) throws IOException {
    Credentials credentials = readCredentials(context);
    return credentials != null
        && verify(password, credentials.salt, credentials.hash, credentials.iterations);
  }

  static void changePassword(Context context, char[] currentPassword, char[] newPassword)
      throws IOException {
    Credentials credentials = readCredentials(context);
    if (credentials == null
        || !verify(currentPassword, credentials.salt, credentials.hash, credentials.iterations)) {
      throw new IOException("The current password is incorrect.");
    }
    writeCredentials(context, newPassword);
    authenticated = true;
  }

  static void authenticate() {
    authenticated = true;
  }

  private static void writeCredentials(Context context, char[] password) throws IOException {
    byte[] salt = new byte[SALT_LENGTH_BYTES];
    new SecureRandom().nextBytes(salt);
    byte[] hash = deriveHash(password, salt, PBKDF2_ITERATIONS);

    AtomicFile file = credentialFile(context);
    FileOutputStream output = null;
    try {
      output = file.startWrite();
      DataOutputStream data = new DataOutputStream(output);
      data.writeInt(FORMAT_VERSION);
      data.writeInt(PBKDF2_ITERATIONS);
      data.writeInt(salt.length);
      data.write(salt);
      data.writeInt(hash.length);
      data.write(hash);
      data.flush();
      file.finishWrite(output);
    } catch (IOException e) {
      if (output != null) {
        file.failWrite(output);
      }
      throw e;
    }
  }

  private static Credentials readCredentials(Context context) throws IOException {
    AtomicFile file = credentialFile(context);
    File baseFile = file.getBaseFile();
    if (!baseFile.exists() && !new File(baseFile.getPath() + ".bak").exists()) {
      return null;
    }

    try (DataInputStream input = new DataInputStream(file.openRead())) {
      int version = input.readInt();
      int iterations = input.readInt();
      int saltLength = input.readInt();
      if (version != FORMAT_VERSION
          || iterations < 10000
          || iterations > 2000000
          || saltLength != SALT_LENGTH_BYTES) {
        throw new IOException("App-lock credential file is invalid.");
      }
      byte[] salt = new byte[saltLength];
      input.readFully(salt);
      int hashLength = input.readInt();
      if (hashLength != HASH_LENGTH_BYTES) {
        throw new IOException("App-lock credential file is invalid.");
      }
      byte[] hash = new byte[hashLength];
      input.readFully(hash);
      if (input.read() != -1) {
        throw new IOException("App-lock credential file is invalid.");
      }
      return new Credentials(salt, hash, iterations);
    } catch (IOException e) {
      throw new IOException("Unable to read app-lock credentials.", e);
    }
  }

  private static boolean verify(
      char[] password, byte[] salt, byte[] expectedHash, int iterations) throws IOException {
    byte[] actualHash = deriveHash(password, salt, iterations);
    return MessageDigest.isEqual(expectedHash, actualHash);
  }

  private static byte[] deriveHash(char[] password, byte[] salt, int iterations) throws IOException {
    PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, HASH_LENGTH_BYTES * 8);
    try {
      return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).getEncoded();
    } catch (Exception e) {
      throw new IOException("Unable to derive password hash.", e);
    } finally {
      spec.clearPassword();
    }
  }

  private static AtomicFile credentialFile(Context context) {
    return new AtomicFile(new File(context.getNoBackupFilesDir(), CREDENTIAL_FILE));
  }

  private static final class Credentials {
    final byte[] salt;
    final byte[] hash;
    final int iterations;

    Credentials(byte[] salt, byte[] hash, int iterations) {
      this.salt = salt;
      this.hash = hash;
      this.iterations = iterations;
    }
  }
}

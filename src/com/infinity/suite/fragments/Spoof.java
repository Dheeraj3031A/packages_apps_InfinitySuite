/*
 * Copyright (C) 2023-2024 the risingOS Android Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.infinity.suite.fragments;

import android.app.Activity;
import android.app.AlertDialog; 
import android.content.Context;
import android.content.ContentResolver;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.os.Handler;
import android.os.SystemProperties;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Toast;
import android.provider.Settings;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.preference.Preference;

import com.android.internal.logging.nano.MetricsProto;
import com.android.internal.util.infinity.InfinityUtils;
import com.android.internal.util.android.PropsHooksUtils;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@SearchIndexable
public class Spoof extends SettingsPreferenceFragment implements Preference.OnPreferenceChangeListener {

    public static final String TAG = "Spoof";
    private static final String SYS_GMS_SPOOF = "persist.sys.pixelprops.gms";
    private static final String SYS_GOOGLE_SPOOF = "persist.sys.pixelprops.google";
    private static final String SYS_PROP_OPTIONS = "persist.sys.pixelprops.all";
    private static final String SYS_GAMEPROP_ENABLED = "persist.sys.gameprops.enabled";
    private static final String SYS_GPHOTOS_SPOOF = "persist.sys.pixelprops.gphotos";
    private static final String KEY_PIF_JSON_FILE_PREFERENCE = "pif_json_file_preference";
    private static final String KEY_GAME_PROPS_JSON_FILE_PREFERENCE = "game_props_json_file_preference";
    private static final String KEY_UPDATE_JSON_BUTTON = "update_pif_json";
    private static final String SYS_ENABLE_TENSOR_FEATURES = "persist.sys.features.tensor";
    private static final String SYS_APP_SPOOF_SELECTOR = "app_spoof_selector";
    private static final String KEYBOX_DATA_KEY = "keybox_data_setting";
    private static final String KEYBOX_DELETE_KEY = "keybox_data_delete";
    
    // Request codes for different file types
    private static final int REQUEST_PIF_JSON = 10001;
    private static final int REQUEST_GAME_PROPS_JSON = 10002;
    private static final int REQUEST_KEYBOX_FILE = 10003;
    
    private ActivityResultLauncher<Intent> mKeyboxFilePickerLauncher;

    private boolean isPixelDevice;
    private boolean includeSystemApps = false;

    private Preference mGmsSpoof;
    private Preference mGoogleSpoof;
    private Preference mGphotosSpoof;
    private Preference mPropOptions;
    private Preference mPifJsonFilePreference;
    private Preference mGamePropsJsonFilePreference;
    private Preference mGamePropsSpoof;
    private Preference mUpdateJsonButton;
    private Preference mTensorFeaturesToggle;
    private Preference mAppSpoofSelector;
    private Preference mKeyboxDataPreference;
    private Preference mKeyboxDeletePreference;

    private Handler mHandler;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mHandler = new Handler();
        addPreferencesFromResource(R.xml.infinity_spoof);

        // Initialize keybox file picker launcher
        mKeyboxFilePickerLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    Uri uri = result.getData().getData();
                    if (uri != null) {
                        loadKeyboxFile(uri);
                    }
                }
            }
        );

        mGamePropsSpoof = findPreference(SYS_GAMEPROP_ENABLED);
        mGphotosSpoof = findPreference(SYS_GPHOTOS_SPOOF);
        mGmsSpoof = findPreference(SYS_GMS_SPOOF);
        mGoogleSpoof = findPreference(SYS_GOOGLE_SPOOF);
        mPropOptions = findPreference(SYS_PROP_OPTIONS);
        mPifJsonFilePreference = findPreference(KEY_PIF_JSON_FILE_PREFERENCE);
        mGamePropsJsonFilePreference = findPreference(KEY_GAME_PROPS_JSON_FILE_PREFERENCE);
        mUpdateJsonButton = findPreference(KEY_UPDATE_JSON_BUTTON);
        mTensorFeaturesToggle = findPreference(SYS_ENABLE_TENSOR_FEATURES);
        mAppSpoofSelector = findPreference(SYS_APP_SPOOF_SELECTOR);
        mKeyboxDataPreference = findPreference(KEYBOX_DATA_KEY);
        mKeyboxDeletePreference = findPreference(KEYBOX_DELETE_KEY);

        String model = SystemProperties.get("ro.product.model");
        isPixelDevice = SystemProperties.get("ro.soc.manufacturer").equals("Google");
        boolean isTensorDevice = model.matches("Pixel [6-9][a-zA-Z ]*");

        mGmsSpoof.setDependency(SYS_PROP_OPTIONS);
        mGphotosSpoof.setDependency(SYS_PROP_OPTIONS);
        
        if (isPixelDevice) {
            mGoogleSpoof.setDefaultValue(false);
            if (isMainlineTensorModel(model)) {
                mGoogleSpoof.setEnabled(false);
                mGoogleSpoof.setSummary(R.string.google_spoof_option_disabled);
            }
        }

        if (isTensorDevice) {
            mTensorFeaturesToggle.setEnabled(false);
            mTensorFeaturesToggle.setSummary(R.string.tensor_spoof_option_disabled);
        }

        if (mAppSpoofSelector != null) {
            mAppSpoofSelector.setOnPreferenceClickListener(preference -> {
                showAppSelectionDialog();
                return true;
            });
        }

        // Keybox preferences
        if (mKeyboxDataPreference != null) {
            mKeyboxDataPreference.setOnPreferenceClickListener(preference -> {
                openKeyboxFileSelector();
                return true;
            });
        }

        if (mKeyboxDeletePreference != null) {
            mKeyboxDeletePreference.setOnPreferenceClickListener(preference -> {
                deleteKeyboxData();
                return true;
            });
        }

        mGmsSpoof.setOnPreferenceChangeListener(this);
        mPropOptions.setOnPreferenceChangeListener(this);
        mGoogleSpoof.setOnPreferenceChangeListener(this);
        mGphotosSpoof.setOnPreferenceChangeListener(this);
        mGamePropsSpoof.setOnPreferenceChangeListener(this);
        mTensorFeaturesToggle.setOnPreferenceChangeListener(this);

        mPifJsonFilePreference.setOnPreferenceClickListener(preference -> {
            openFileSelector(REQUEST_PIF_JSON);
            return true;
        });

        mGamePropsJsonFilePreference.setOnPreferenceClickListener(preference -> {
            openFileSelector(REQUEST_GAME_PROPS_JSON);
            return true;
        });
        
        mUpdateJsonButton.setOnPreferenceClickListener(preference -> {
            updatePropertiesFromUrl("https://raw.githubusercontent.com/ProjectInfinity-X/vendor_extras/refs/heads/15/pif/pif.json");
            return true;
        });
        
        Preference showPropertiesPref = findPreference("show_pif_properties");
        if (showPropertiesPref != null) {
            showPropertiesPref.setOnPreferenceClickListener(preference -> {
                showPropertiesDialog();
                return true;
            });
        }
    }
    
    private boolean isMainlineTensorModel(String model) {
        return model.matches("Pixel [8-9][a-zA-Z ]*");
    }

    private void openKeyboxFileSelector() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("text/xml");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        mKeyboxFilePickerLauncher.launch(intent);
    }

    private void deleteKeyboxData() {
        Settings.Secure.putString(getContext().getContentResolver(),
                Settings.Secure.KEYBOX_DATA, null);
        Toast.makeText(getContext(), "Keybox data cleared", Toast.LENGTH_SHORT).show();
    }

    private void openFileSelector(int requestCode) {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        switch (requestCode) {
            case REQUEST_PIF_JSON:
            case REQUEST_GAME_PROPS_JSON:
                intent.setType("application/json");
                break;
            case REQUEST_KEYBOX_FILE:
                intent.setType("text/xml"); // Keybox files are XML
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                break;
        }
        startActivityForResult(intent, requestCode);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == Activity.RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri != null) {
                switch (requestCode) {
                    case REQUEST_PIF_JSON:
                        loadPifJson(uri);
                        break;
                    case REQUEST_GAME_PROPS_JSON:
                        loadGameSpoofingJson(uri);
                        break;
                    case REQUEST_KEYBOX_FILE:
                        loadKeyboxFile(uri);
                        break;
                }
            }
        }
    }

    private void loadKeyboxFile(Uri uri) {
        Log.d(TAG, "Loading Keybox XML file from URI: " + uri.toString());
        
        if (uri == null ||
            (!uri.toString().endsWith(".xml") &&
             !"text/xml".equals(getContext().getContentResolver().getType(uri)))) {
            Toast.makeText(getContext(), "Invalid file selected", Toast.LENGTH_SHORT).show();
            return;
        }

        try (InputStream inputStream = getContext().getContentResolver().openInputStream(uri);
             BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream))) {

            StringBuilder xmlContent = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                xmlContent.append(line).append('\n');
            }

            String xml = xmlContent.toString();
            if (!validateKeyboxXml(xml)) {
                Toast.makeText(getContext(), "Invalid XML: missing required keybox data", Toast.LENGTH_SHORT).show();
                return;
            }

            Settings.Secure.putString(getContext().getContentResolver(),
                    Settings.Secure.KEYBOX_DATA, xml);
            Toast.makeText(getContext(), "Keybox XML file loaded successfully", Toast.LENGTH_SHORT).show();

        } catch (Exception e) {
            Log.e(TAG, "Failed to read keybox XML file", e);
            Toast.makeText(getContext(), "Failed to read keybox XML", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean validateKeyboxXml(String xml) {
        boolean hasPrivKey = false;
        boolean hasEcdsaKey = false, hasRsaKey = false;
        int ecdsaCertCount = 0, rsaCertCount = 0;
        int numberOfKeyboxes = -1;

        try {
            XmlPullParser parser = XmlPullParserFactory.newInstance().newPullParser();
            parser.setInput(new StringReader(xml));

            String currentAlg = null;

            for (int eventType = parser.next(); eventType != XmlPullParser.END_DOCUMENT; eventType = parser.next()) {
                if (eventType == XmlPullParser.START_TAG) {
                    String name = parser.getName();
                    switch (name) {
                        case "NumberOfKeyboxes":
                            parser.next(); // move to TEXT event
                            if (parser.getEventType() == XmlPullParser.TEXT) {
                                try {
                                    numberOfKeyboxes = Integer.parseInt(parser.getText().trim());
                                } catch (NumberFormatException e) {
                                    numberOfKeyboxes = -1;
                                }
                            }
                            break;
                        case "Key":
                            currentAlg = parser.getAttributeValue(null, "algorithm");
                            if ("ecdsa".equalsIgnoreCase(currentAlg)) {
                                hasEcdsaKey = true;
                            } else if ("rsa".equalsIgnoreCase(currentAlg)) {
                                hasRsaKey = true;
                            } else {
                                currentAlg = null; // unsupported key
                            }
                            break;
                        case "PrivateKey":
                            hasPrivKey = true;
                            break;
                        case "Certificate":
                            if ("ecdsa".equalsIgnoreCase(currentAlg)) {
                                ecdsaCertCount++;
                            } else if ("rsa".equalsIgnoreCase(currentAlg)) {
                                rsaCertCount++;
                            }
                            break;
                    }
                } else if (eventType == XmlPullParser.END_TAG && "Key".equals(parser.getName())) {
                    currentAlg = null;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "XML validation failed", e);
            return false;
        }

        return numberOfKeyboxes == 1
                && hasPrivKey
                && hasEcdsaKey && hasRsaKey
                && ecdsaCertCount == 3 && rsaCertCount == 3;
    }

    private void showPropertiesDialog() {
        StringBuilder properties = new StringBuilder();
        try {
            JSONObject jsonObject = new JSONObject();
            String[] keys = {
                "persist.sys.pihooks_ID",
                "persist.sys.pihooks_BRAND",
                "persist.sys.pihooks_DEVICE",
                "persist.sys.pihooks_FINGERPRINT",
                "persist.sys.pihooks_MANUFACTURER",
                "persist.sys.pihooks_MODEL",
                "persist.sys.pihooks_PRODUCT",
                "persist.sys.pihooks_SECURITY_PATCH",
                "persist.sys.pihooks_DEVICE_INITIAL_SDK_INT"
            };
            for (String key : keys) {
                String value = SystemProperties.get(key, null);
                if (value != null) {
                    String buildKey = key.replace("persist.sys.pihooks_", "");
                    jsonObject.put(buildKey, value);
                }
            }
            properties.append(jsonObject.toString(4));
        } catch (JSONException e) {
            Log.e(TAG, "Error creating JSON from properties", e);
            properties.append(getString(R.string.error_loading_properties));
        }
        new AlertDialog.Builder(getContext())
            .setTitle(R.string.show_pif_properties_title)
            .setMessage(properties.toString())
            .setPositiveButton(android.R.string.ok, null)
            .show();
    }

    private void updatePropertiesFromUrl(String urlString) {
        new Thread(() -> {
            try {
                URL url = new URL(urlString);
                HttpURLConnection urlConnection = (HttpURLConnection) url.openConnection();
                try (InputStream inputStream = urlConnection.getInputStream()) {
                    String json = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
                    Log.d(TAG, "Downloaded JSON data: " + json);
                    JSONObject jsonObject = new JSONObject(json);
                    String spoofedModel = jsonObject.optString("MODEL", "Unknown model");
                    for (Iterator<String> it = jsonObject.keys(); it.hasNext(); ) {
                        String key = it.next();
                        String value = jsonObject.getString(key);
                        Log.d(TAG, "Setting property: persist.sys.pihooks_" + key + " = " + value);
                        SystemProperties.set("persist.sys.pihooks_" + key, value);
                    }
                    mHandler.post(() -> {
                        String toastMessage = getString(R.string.toast_spoofing_success, spoofedModel);
                        Toast.makeText(getContext(), toastMessage, Toast.LENGTH_LONG).show();
                    });

                } finally {
                    urlConnection.disconnect();
                }
            } catch (Exception e) {
                Log.e(TAG, "Error downloading JSON or setting properties", e);
                mHandler.post(() -> {
                    Toast.makeText(getContext(), R.string.toast_spoofing_failure, Toast.LENGTH_LONG).show();
                });
            }
            mHandler.postDelayed(() -> {
                InfinityUtils.showSystemRestartDialog(getContext());
            }, 1250);
        }).start();
    }

    private void loadPifJson(Uri uri) {
        Log.d(TAG, "Loading PIF JSON from URI: " + uri.toString());
        try (InputStream inputStream = getActivity().getContentResolver().openInputStream(uri)) {
            if (inputStream != null) {
                String json = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
                Log.d(TAG, "PIF JSON data: " + json);
                JSONObject jsonObject = new JSONObject(json);
                for (Iterator<String> it = jsonObject.keys(); it.hasNext(); ) {
                    String key = it.next();
                    String value = jsonObject.getString(key);
                    Log.d(TAG, "Setting PIF property: persist.sys.pihooks_" + key + " = " + value);
                    SystemProperties.set("persist.sys.pihooks_" + key, value);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error reading PIF JSON or setting properties", e);
        }
        mHandler.postDelayed(() -> {
            InfinityUtils.showSystemRestartDialog(getContext());
        }, 1250);
    }

    private void loadGameSpoofingJson(Uri uri) {
        Log.d(TAG, "Loading Game Props JSON from URI: " + uri.toString());
        try (InputStream inputStream = getActivity().getContentResolver().openInputStream(uri)) {
            if (inputStream != null) {
                String json = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
                Log.d(TAG, "Game Props JSON data: " + json);
                JSONObject jsonObject = new JSONObject(json);
                for (Iterator<String> it = jsonObject.keys(); it.hasNext(); ) {
                    String key = it.next();
                    if (key.startsWith("PACKAGES_") && !key.endsWith("_DEVICE")) {
                        String deviceKey = key + "_DEVICE";
                        if (jsonObject.has(deviceKey)) {
                            JSONObject deviceProps = jsonObject.getJSONObject(deviceKey);
                            JSONArray packages = jsonObject.getJSONArray(key);
                            for (int i = 0; i < packages.length(); i++) {
                                String packageName = packages.getString(i);
                                Log.d(TAG, "Spoofing package: " + packageName);
                                setGameProps(packageName, deviceProps);
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error reading Game Props JSON or setting properties", e);
        }
        mHandler.postDelayed(() -> {
            InfinityUtils.showSystemRestartDialog(getContext());
        }, 1250);
    }

    private void setGameProps(String packageName, JSONObject deviceProps) {
        try {
            for (Iterator<String> it = deviceProps.keys(); it.hasNext(); ) {
                String key = it.next();
                String value = deviceProps.getString(key);
                String systemPropertyKey = "persist.sys.gameprops." + packageName + "." + key;
                SystemProperties.set(systemPropertyKey, value);
                Log.d(TAG, "Set system property: " + systemPropertyKey + " = " + value);
            }
        } catch (JSONException e) {
            Log.e(TAG, "Error parsing device properties", e);
        }
    }

    private void showAppSelectionDialog() {
        new Thread(() -> {
            PackageManager pm = getContext().getPackageManager();
            List<ApplicationInfo> allApps = pm.getInstalledApplications(0);
            List<ApplicationInfo> filteredApps = allApps.stream()
                    .filter(app -> includeSystemApps || (app.flags & ApplicationInfo.FLAG_SYSTEM) == 0)
                    .filter(app -> (app.flags & ApplicationInfo.FLAG_HAS_CODE) != 0)
                    .filter(app -> !app.packageName.equals(app.loadLabel(pm).toString())) // auto generated overlays usually use the package name as app label
                    .sorted(Comparator.comparing(app -> app.loadLabel(pm).toString()))
                    .collect(Collectors.toList());
            Set<String> selectedPackages = new HashSet<>(Arrays.asList(SystemProperties.get("persist.sys.spoof.extra", "").split(",")));
            Set<String> defaultPackages = new HashSet<>(Arrays.asList(PropsHooksUtils.DEFAULT_PACKAGES_TO_SPOOF));
            selectedPackages.addAll(defaultPackages);
            mHandler.post(() -> {
                AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
                builder.setTitle(R.string.select_apps_to_spoof);
                LinearLayout layout = new LinearLayout(getContext());
                layout.setOrientation(LinearLayout.VERTICAL);
                layout.setPadding(32, 32, 32, 32);
                EditText searchBar = new EditText(getContext());
                searchBar.setHint(R.string.search_apps);
                layout.addView(searchBar);
                ListView listView = new ListView(getContext());
                layout.addView(listView);
                ArrayAdapter<String> adapter = new ArrayAdapter<>(getContext(), android.R.layout.simple_list_item_multiple_choice);
                listView.setAdapter(adapter);
                listView.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
                Map<String, ApplicationInfo> appMap = new HashMap<>();
                for (ApplicationInfo app : filteredApps) {
                    String label = app.loadLabel(pm).toString();
                    adapter.add(label);
                    appMap.put(label, app);
                }
                for (int i = 0; i < adapter.getCount(); i++) {
                    String label = adapter.getItem(i);
                    ApplicationInfo app = appMap.get(label);
                    if (app != null && selectedPackages.contains(app.packageName)) {
                        listView.setItemChecked(i, true);
                    }
                }
                searchBar.addTextChangedListener(new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        String query = s.toString().toLowerCase();
                        adapter.clear();
                        for (ApplicationInfo app : filteredApps) {
                            if (app.loadLabel(pm).toString().toLowerCase().contains(query)) {
                                adapter.add(app.loadLabel(pm).toString());
                            }
                        }
                    }
                    @Override
                    public void afterTextChanged(Editable s) {}
                });
                listView.setOnItemClickListener((parent, view, position, id) -> {
                    String label = adapter.getItem(position);
                    ApplicationInfo app = appMap.get(label);
                    if (app != null) {
                        String packageName = app.packageName;
                        if (defaultPackages.contains(packageName)) {
                            Toast.makeText(getContext(), R.string.toast_app_spoofing_default_package, Toast.LENGTH_SHORT).show();
                            listView.setItemChecked(position, true);
                        } else {
                            if (listView.isItemChecked(position)) {
                                PropsHooksUtils.addExtraPackage(packageName);
                                selectedPackages.add(packageName);
                                Toast.makeText(getContext(), getString(R.string.toast_app_spoofing_success_add, label), Toast.LENGTH_SHORT).show();
                            } else {
                                PropsHooksUtils.removeExtraPackage(packageName);
                                selectedPackages.remove(packageName);
                                Toast.makeText(getContext(), getString(R.string.toast_app_spoofing_success_remove, label), Toast.LENGTH_SHORT).show();
                            }
                        }
                    }
                });
                builder.setView(layout);
                builder.setPositiveButton(R.string.save, (dialog, which) -> InfinityUtils.showSystemRestartDialog(getContext()));
                builder.setNegativeButton(android.R.string.cancel, null);
                builder.setNeutralButton(R.string.toggle_system_apps, (dialog, which) -> {
                    includeSystemApps = !includeSystemApps;
                    showAppSelectionDialog();
                });
                builder.show();
            });
        }).start();
    }

    private void showAppSelectionDialogWithSystemApps(boolean showSystemApps) {
        includeSystemApps = showSystemApps;
        showAppSelectionDialog();
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (preference == mGmsSpoof 
            || preference == mPropOptions
            || preference == mGoogleSpoof
            || preference == mGphotosSpoof
            || preference == mGamePropsSpoof) {
            InfinityUtils.showSystemRestartDialog(getContext());
            return true;
        }
        if (preference == mTensorFeaturesToggle) {
            boolean enabled = (Boolean) newValue;
            SystemProperties.set(SYS_ENABLE_TENSOR_FEATURES, enabled ? "true" : "false");
            InfinityUtils.showSystemRestartDialog(getContext());
            return true;
        }
        return false;
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.VIEW_UNKNOWN;
    }

    /**
     * For search
     */
    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.infinity_spoof) {

                @Override
                public List<String> getNonIndexableKeys(Context context) {
                    List<String> keys = super.getNonIndexableKeys(context);

                    return keys;
                }
            };
}

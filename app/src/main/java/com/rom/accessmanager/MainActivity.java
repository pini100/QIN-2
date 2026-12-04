package com.rom.accessmanager;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceCategory;
import android.preference.PreferenceScreen;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.Switch;
import android.widget.Toast;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Accessibility services screen in the style of the classic Settings app. */
public class MainActivity extends PreferenceActivity {

    private AlertDialog dialog;

    /** Plain preference that shows a read-only Switch (no change listener, so no recycling bugs). */
    private static class ServicePreference extends Preference {
        private boolean checked;

        ServicePreference(Context context) {
            super(context);
            setWidgetLayoutResource(R.layout.pref_switch_widget);
            setPersistent(false);
        }

        void setChecked(boolean value) {
            if (checked != value) {
                checked = value;
                notifyChanged();
            }
        }

        boolean isChecked() {
            return checked;
        }

        @Override
        protected void onBindView(View view) {
            super.onBindView(view);
            View s = view.findViewById(R.id.state_switch);
            if (s instanceof Switch) {
                ((Switch) s).setChecked(checked);
            }
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle(R.string.accessibility_title);
        setPreferenceScreen(getPreferenceManager().createPreferenceScreen(this));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (dialog != null) {
            dialog.dismiss();
            dialog = null;
        }
    }

    private void refresh() {
        PreferenceScreen screen = getPreferenceScreen();
        screen.removeAll();

        AccessibilityManager am =
                (AccessibilityManager) getSystemService(Context.ACCESSIBILITY_SERVICE);
        List<AccessibilityServiceInfo> installed = am.getInstalledAccessibilityServiceList();
        Set<String> enabled = getEnabledServices();
        PackageManager pm = getPackageManager();

        PreferenceCategory category = new PreferenceCategory(this);
        category.setTitle(R.string.services_category);
        screen.addPreference(category);

        if (installed.isEmpty()) {
            Preference none = new Preference(this);
            none.setTitle(R.string.empty);
            none.setSelectable(false);
            category.addPreference(none);
            return;
        }

        // How many services does each app have?
        Map<String, Integer> perPackage = new HashMap<String, Integer>();
        for (AccessibilityServiceInfo info : installed) {
            String pkg = info.getResolveInfo().serviceInfo.packageName;
            Integer n = perPackage.get(pkg);
            perPackage.put(pkg, n == null ? 1 : n + 1);
        }

        for (final AccessibilityServiceInfo info : installed) {
            final ResolveInfo ri = info.getResolveInfo();
            final String pkg = ri.serviceInfo.packageName;
            final String flat = new ComponentName(pkg, ri.serviceInfo.name).flattenToString();
            final CharSequence label = ri.loadLabel(pm);
            CharSequence appLabel = pm.getApplicationLabel(ri.serviceInfo.applicationInfo);

            // Summary tells services of the same app apart
            String summary = null;
            if (!label.toString().equals(String.valueOf(appLabel))) {
                summary = String.valueOf(appLabel);
            }
            if (perPackage.get(pkg) > 1) {
                String name = ri.serviceInfo.name;
                String shortName = name.substring(name.lastIndexOf('.') + 1);
                summary = summary == null ? shortName : summary + " \u2022 " + shortName;
            }

            final ServicePreference pref = new ServicePreference(this);
            pref.setTitle(label);
            if (summary != null) {
                pref.setSummary(summary);
            }
            pref.setIcon(ri.loadIcon(pm));
            pref.setChecked(enabled.contains(flat));
            pref.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
                @Override
                public boolean onPreferenceClick(Preference preference) {
                    if (pref.isChecked()) {
                        if (setService(flat, false)) {
                            pref.setChecked(false);
                        }
                    } else {
                        confirmEnable(info, label, flat, pref);
                    }
                    return true;
                }
            });
            category.addPreference(pref);
        }
    }

    private void confirmEnable(AccessibilityServiceInfo info, CharSequence label,
                               final String flat, final ServicePreference pref) {
        if (dialog != null && dialog.isShowing()) {
            return;
        }
        CharSequence description = info.loadDescription(getPackageManager());
        String message = getString(R.string.enable_message, label);
        if (!TextUtils.isEmpty(description)) {
            message = message + "\n\n" + description;
        }
        dialog = new AlertDialog.Builder(this)
                .setTitle(getString(R.string.enable_title, label))
                .setMessage(message)
                .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (setService(flat, true)) {
                            pref.setChecked(true);
                        }
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private Set<String> getEnabledServices() {
        Set<String> result = new LinkedHashSet<String>();
        String value = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (!TextUtils.isEmpty(value)) {
            for (String s : value.split(":")) {
                ComponentName cn = ComponentName.unflattenFromString(s);
                if (cn != null) {
                    result.add(cn.flattenToString());
                }
            }
        }
        return result;
    }

    private boolean setService(String flat, boolean on) {
        Set<String> enabled = getEnabledServices();
        if (on) {
            enabled.add(flat);
        } else {
            enabled.remove(flat);
        }
        try {
            ContentResolver cr = getContentResolver();
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    TextUtils.join(":", enabled));
            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED,
                    enabled.isEmpty() ? 0 : 1);
            return true;
        } catch (SecurityException e) {
            Toast.makeText(this, R.string.no_permission, Toast.LENGTH_LONG).show();
            return false;
        }
    }
}

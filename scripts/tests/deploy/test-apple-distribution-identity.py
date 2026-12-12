"""Keep Apple builds and distribution pointed at the same registered app."""

import pathlib
import plistlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
APP_ID = "studio.hypertext.apps.logdate"
TEAM_ID = "T95VDD3A4W"


class AppleDistributionIdentityTests(unittest.TestCase):
    def test_ios_signing_and_export_use_the_same_app(self):
        config = (ROOT / "iosApp/Configuration/Config.xcconfig").read_text()
        settings = dict(re.findall(r"^(\w+)\s*=\s*(\S+)", config, re.MULTILINE))
        self.assertEqual(settings["BUNDLE_ID"], APP_ID)
        self.assertEqual(settings["TEAM_ID"], TEAM_ID)
        project = (ROOT / "iosApp/iosApp.xcodeproj/project.pbxproj").read_text()
        self.assertEqual(
            set(re.findall(r"PRODUCT_BUNDLE_IDENTIFIER = ([^;]+);", project)),
            {'"${BUNDLE_ID}"'},
        )
        self.assertEqual(
            set(re.findall(r"DEVELOPMENT_TEAM = ([^;]+);", project)), {TEAM_ID}
        )
        with (ROOT / "iosApp/Configuration/ExportOptions.plist").open("rb") as source:
            export = plistlib.load(source)
        self.assertEqual(export["teamID"], TEAM_ID)
        self.assertEqual(set(export["provisioningProfiles"]), {APP_ID})

    def test_background_sync_registration_matches_the_permitted_task(self):
        with (ROOT / "iosApp/iosApp/Info.plist").open("rb") as source:
            info = plistlib.load(source)
        delegate = (ROOT / "iosApp/iosApp/AppDelegate.swift").read_text()
        task = re.search(r'syncTaskIdentifier = "([^"]+)"', delegate).group(1)
        self.assertEqual(task, APP_ID + ".sync.refresh")
        self.assertEqual(info["BGTaskSchedulerPermittedIdentifiers"], [task])
        self.assertEqual(info["CFBundleIdentifier"], "$(PRODUCT_BUNDLE_IDENTIFIER)")
        self.assertEqual(info["CFBundleURLTypes"][0]["CFBundleURLName"], APP_ID)
        self.assertTrue(
            {"studio.hypertext.logdate", "logdate"}.issubset(
                info["CFBundleURLTypes"][0]["CFBundleURLSchemes"]
            )
        )

    def test_compose_framework_and_mac_distribution_have_explicit_ids(self):
        gradle = (ROOT / "app/compose-main/build.gradle.kts").read_text()
        self.assertEqual(re.findall(r'bundleID = "([^"]+)"', gradle), [APP_ID])
        self.assertEqual(
            re.findall(r'binaryOption\("bundleId", "([^"]+)"\)', gradle),
            [APP_ID + ".compose"],
        )


if __name__ == "__main__":
    unittest.main()

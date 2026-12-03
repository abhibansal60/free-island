#!/usr/bin/env python3
"""Self-check of tools/budget/check.py. Usage: python tools/budget/test_check.py"""
import unittest

from check import MAX_APK_BYTES, parse_permissions, violations

BT = "android.permission.BLUETOOTH_CONNECT"
INTERNET = "android.permission.INTERNET"
LIMITS = {"apk_max_bytes": 1000, "permissions": [BT]}
DUMP = f"""package: dev.abhibansal.freeisland
uses-permission: name='{BT}'
permission: dev.abhibansal.freeisland.OWN
uses-permission-sdk-23: name='{INTERNET}'
"""


class Budget(unittest.TestCase):
    def test_the_stored_size_passes(self):
        self.assertEqual([], violations(1000, {BT}, LIMITS))

    def test_a_smaller_apk_must_lower_the_limit(self):
        self.assertIn("lower apk_max_bytes to 999", violations(999, {BT}, LIMITS)[0])

    def test_one_byte_over_fails(self):
        self.assertIn("1 over", violations(1001, {BT}, LIMITS)[0])

    def test_stored_limit_cannot_pass_the_budget(self):
        over = MAX_APK_BYTES + 1
        self.assertTrue(violations(over, {BT}, {**LIMITS, "apk_max_bytes": over}))

    def test_new_and_removed_permissions_fail(self):
        self.assertIn("new permission x", violations(1000, {BT, "x"}, LIMITS)[0])
        self.assertIn("is gone", violations(1000, set(), LIMITS)[0])

    def test_internet_fails_even_when_stored(self):
        self.assertTrue(violations(1000, {BT, INTERNET}, {**LIMITS, "permissions": [BT, INTERNET]}))

    def test_reads_requested_permissions_only(self):
        self.assertEqual({BT, INTERNET}, parse_permissions(DUMP))

    def test_unreadable_dump_is_an_error_not_an_empty_list(self):
        with self.assertRaises(ValueError):
            parse_permissions("")


if __name__ == "__main__":
    unittest.main()

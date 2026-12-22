#!/usr/bin/env python3
"""The accessibility check reports controls a screen reader can't explain, and nothing else."""

import importlib.util
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parents[2] / "check_accessibility_contract.py"
spec = importlib.util.spec_from_file_location("check_accessibility_contract", SCRIPT)
check = importlib.util.module_from_spec(spec)
spec.loader.exec_module(check)


def lines(source: str, name: str = "Screen.kt") -> list[int]:
    return [line for line, _ in check.problems(name, source)]


class AccessibilityContractTest(unittest.TestCase):
    def test_a_tap_without_a_role_is_reported_where_it_is(self) -> None:
        self.assertEqual([2, 3], lines("Box(\n    Modifier.clickable { open() },\n    Modifier.clickable(enabled = on) { open() },\n)"))

    def test_a_tap_that_says_what_it_is_passes(self) -> None:
        self.assertEqual([], lines("Modifier.clickable(\n    role = Role.Button,\n    onClick = { open(id) },\n)"))
        self.assertEqual([], lines("Modifier.clickableButton { open() }"))

    def test_a_checkbox_needs_a_row_that_toggles_it(self) -> None:
        self.assertEqual([1], lines("Checkbox(checked = on, onCheckedChange = { set(it) })"))
        self.assertEqual([], lines("Checkbox(checked = on, onCheckedChange = null)"))
        self.assertEqual([], lines("LabeledCheckbox(checked = on, onCheckedChange = { set(it) }) { Text(label) }"))

    def test_a_slider_needs_a_name_and_a_value(self) -> None:
        self.assertEqual([1], lines("Slider(state = state, modifier = Modifier.fillMaxWidth())"))
        self.assertEqual([], lines("Slider(state = state, modifier = Modifier.sliderValue(name = a, value = b))"))

    def test_comments_strings_and_the_shared_pieces_are_left_alone(self) -> None:
        self.assertEqual([], lines('// Modifier.clickable { }\n/* Checkbox(a) */\nval name = "Slider(x)"'))
        self.assertEqual([], lines("fun Modifier.touch() = clickable(enabled) { }", name="AccessibilityModifiers.kt"))


if __name__ == "__main__":
    unittest.main()

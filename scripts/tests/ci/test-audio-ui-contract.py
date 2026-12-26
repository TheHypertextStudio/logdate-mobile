#!/usr/bin/env python3
"""The audio check reports home-made waveforms and fixed colors on audio screens, and nothing else."""

import importlib.util
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parents[2] / "check_audio_ui_contract.py"
spec = importlib.util.spec_from_file_location("check_audio_ui_contract", SCRIPT)
check = importlib.util.module_from_spec(spec)
spec.loader.exec_module(check)

SHARED = "client/ui/src/commonMain/kotlin/app/logdate/ui/audio/waveform/SoundWaveform.kt"


def lines(source: str, path: str = "client/feature/x/src/commonMain/kotlin/Screen.kt") -> list[int]:
    return [line for line, _ in check.problems(path, source)]


class AudioUiContractTest(unittest.TestCase):
    def test_a_home_made_waveform_is_reported_where_it_is(self) -> None:
        source = "@Composable\nprivate fun TinyWaveform(levels: List<Float>) {\n    Canvas(Modifier) { }\n}\n"
        self.assertEqual([2], lines(source))
        self.assertEqual([], lines(source, SHARED))

    def test_wrapping_the_shared_waveform_passes(self) -> None:
        source = (
            "@Composable\nfun CardWaveform(levels: List<Float>) {\n    SoundWaveform(levels, 0f)\n}\n\n"
            "@Composable\nfun Dot() {\n    Canvas(Modifier) { }\n}\n"
        )
        self.assertEqual([], lines(source))

    def test_fixed_colors_are_reported_only_on_audio_screens(self) -> None:
        source = "@Composable\nfun Panel() {\n    Box(Modifier.background(Color(0xFF1A1A1A)))\n    Text(a, color = Color.White)\n}\n"
        self.assertEqual([3, 4], lines(source, "client/feature/x/src/commonMain/kotlin/AudioPanel.kt"))
        self.assertEqual([], lines(source))

    def test_comments_and_transparent_are_left_alone(self) -> None:
        source = "@Composable\n// Color.White\nfun Panel() { Box(Modifier.background(Color.Transparent)) }\n"
        self.assertEqual([], lines(source, "client/feature/x/src/commonMain/kotlin/VoicePanel.kt"))


if __name__ == "__main__":
    unittest.main()

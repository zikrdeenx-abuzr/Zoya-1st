import tempfile
import unittest
from pathlib import Path
from build_doctor import java_major, gradle_version, sdk_status
import os

class DoctorTests(unittest.TestCase):
    def test_java17(self): self.assertEqual(java_major('javac 17.0.12'),17)
    def test_java21(self): self.assertEqual(java_major('javac 21.0.4'),21)
    def test_java8(self): self.assertEqual(java_major('javac 1.8.0_222'),8)
    def test_java_missing(self): self.assertIsNone(java_major(''))
    def test_gradle89(self): self.assertEqual(gradle_version('\nGradle 8.9\n'), '8.9')
    def test_gradle_other(self): self.assertEqual(gradle_version('Gradle 8.10.2\n'),'8.10.2')
    def test_gradle_missing(self): self.assertIsNone(gradle_version('not found'))
    def test_sdk_missing(self): self.assertEqual(sdk_status(None),(False,False))
    def test_sdk_partial(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'platforms/android-35/android.jar';p.parent.mkdir(parents=True);p.touch()
            self.assertEqual(sdk_status(d),(True,False))
    def test_sdk_complete(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/'platforms/android-35/android.jar';p.parent.mkdir(parents=True);p.touch()
            q=Path(d)/'build-tools/35.0.0'/('aapt2.exe' if os.name=='nt' else 'aapt2');q.parent.mkdir(parents=True);q.touch()
            self.assertEqual(sdk_status(d),(True,True))
if __name__=='__main__': unittest.main()

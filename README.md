# Midi23D
**Midi23D** is a tool made in Java that converts every note of a .midi music into GCODE instructions to send directly to a 3D printer.

![GUI](https://cavallium.it/assets/midi23d/midi-gui.png)

# How it works?
Every 3D printer has 3 or more particular motors, called *stepper motors*. Despite of the regular DC motors their angular speed and rotation be controlled very precisely.

Sending an impulse to that motors, in addition to result in a rotation, it will produce a sound, that it can be modulated by changing it.

With the GCODE you can tell to the 3D printer extruder to go in a position with a determined speed.

Setting the right speed for each motor by sending to the printer only the position and the total speed seems difficult, but it's quite easy.
You must use this formula: https://cavallium.it/assets/midi23d/delta.svg

In this way you can control simultaneously one note for each motor.

# Usage
First of all, download ***Midi23D*** ([***Cross-platform .jar file***](https://cavallium.it/assets/midi23d/Midi23D.jar))

Run the program by executing this code into your terminal:
**java -jar Midi23D.jar <input-file.mid> <output-file.gcode> <speed-multiplier> <tone-multiplier> <motor-test>**
(Motor-test is a boolean (true/false) parameter that if it's true it plays the same notes on all the motors. It helps when you try to accord each motor speed).

Insert the parameters that asks to you.

Drag and drop the generated file into Repetier Host or your program that controls your printer.

Enjoy

# [Download samples and MIDIs](https://cavallium.it/Midi23D)

# Videos
[![Video](http://img.youtube.com/vi/4rcnu8j1Xqk/0.jpg)](https://www.youtube.com/embed/4rcnu8j1Xqk)

# Bambu Lab P1S (CoreXY)
Select **Bambu Lab P1S (CoreXY)** in the Model list. Music is played only by the two belt motors (A = X+Y, B = X−Y), with real CoreXY kinematics, so two notes can play at once. No Z music, no extruder, no heating, no buzzer (M300/M1006), no bed leveling, no purge and no filament loading.

* Defaults: song speed 0.5, tone 1, 80 steps/mm on both motors, area X/Y 28–228 mm, Z clearance 10 mm, acceleration 5000 mm/s². **These are initial values, not confirmed specifications.**
* **Calibration wizard...** guides you step by step: it creates the 440 Hz test file, explains how to run it and measure it with a phone tuner (or the computer microphone), calculates new steps/mm = steps/mm × measured Hz / 440, applies and saves it (`~/.midi23d/p1s-calibration.properties`), and repeats with a verification file until both motors are within ±2 Hz. It ends with an accuracy report.
* The panel shows the estimated playback time and checks the generated movement boundaries. Every export is read back and validated.
* Command line: `java -jar Midi23D.jar --p1s song.mid song.gcode [speed=0.5] [tone=1] [stepsA=80] [stepsB=80] [minX maxX minY maxY]`, plus `--p1s-calibration out.gcode` and `--validate-p1s file.gcode`.
* Keep the printer in the *Standard* speed mode during playback: other speed modes scale the feedrate, and that changes the pitch.

# Download
Get the latest build from the [Releases page](../../releases): `Midi23D-windows.zip` (unzip and run `Midi23D.exe`, Java included) or `Midi23D.jar` (`java -jar Midi23D.jar`, needs Java 8+).
A beginner guide with screenshots is in [docs/TUTORIAL.md](docs/TUTORIAL.md).

# Build
You need a JDK 17 or newer ([Adoptium](https://adoptium.net)) and `curl`. On Windows, run the script from Git Bash.

```bash
./build.sh          # -> dist/Midi23D.jar
./build.sh --exe    # -> also dist/Midi23D-windows/Midi23D.exe and dist/Midi23D-windows.zip
```

The script downloads the three libraries from Maven Central, compiles the code and packs one runnable jar. The original Maven build file (`pom.xml`) is still there as well.

To publish a release, push a version tag: `git tag v1.0.0 && git push origin v1.0.0`. The GitHub Actions workflow (`.github/workflows/release.yml`) builds both files and attaches them to the release.

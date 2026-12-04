# Midi23D on a Bambu Lab P1S – step-by-step tutorial

Turn a MIDI song into G-code that makes your **Bambu Lab P1S** play music with its two X/Y belt motors.
No heating, no filament, no buzzer: only the toolhead moves.

> **Midi23D never sends anything to the printer.** You always copy and start the files yourself.

---

## What you need

| | |
|---|---|
| 💻 | A Windows PC with Midi23D (`Midi23D-master\dist\Midi23D-windows\Midi23D.exe`) |
| 🎵 | A MIDI file (`.mid`), for example *Undertale – Spear of Justice* |
| 🖨️ | Your Bambu Lab P1S and its microSD card (or Bambu Studio) |
| 📱 | Your Samsung phone with a free tuner app (only for calibration) |

---

## 1. Start Midi23D

Open **File Explorer → Downloads → Midi23D-master → dist → Midi23D-windows** and double-click **Midi23D.exe**.

> Keep the `app` and `runtime` folders next to `Midi23D.exe`. To move the program, move the whole `Midi23D-windows` folder.

![Midi23D when it starts](images/01_start.png)

---

## 2. Open your song

Click **Open...** (bottom left) and choose your `.mid` file. The song appears on the left with two settings:

- **Song speed** – `1` = original tempo, `0.5` = half speed (notes last twice as long, the pitch stays the same).
- **Tone multiplier** – `1` = original notes, `2` = one octave higher.

![Song loaded](images/02_song_loaded.png)

---

## 3. Choose **Bambu Lab P1S (CoreXY)**

Open the **Model** list (top right) and pick **Bambu Lab P1S (CoreXY)** – it is the last entry.

![The Model list](images/03_model_list.png)

Midi23D now:

- sets **Song speed 0.5** and **Tone multiplier 1** automatically,
- hides the Z / extruder settings (they are not used on the P1S),
- shows the P1S panel with the **estimated playback time** and a **boundary check** (green ✔ = all moves stay inside the safe area).

![P1S selected](images/04_p1s_selected.png)

### The P1S settings

| Setting | Default | What it means |
|---|---|---|
| Motor A / Motor B (steps/mm) | 80 / 80 | How Midi23D drives the two belt motors. **Set by the calibration wizard** (step 4). |
| X min / X max / Y min / Y max | 28 / 228 | The safe area for the toolhead (200 × 200 mm, in the middle of the bed). |
| Z clearance | 10 mm | The bed goes down 10 mm after homing, so the nozzle never touches it. |
| Accel mm/s² | 5000 | Acceleration while playing. |
| Max mm/s | 300 | Notes that would need a faster move are played one octave lower. |
| Loud motors | ✔ on | Restores the normal motor current and switches off Bambu's motor noise reduction, so you can hear the music. |

Buttons: **P1S defaults** (restore everything), **Calibration wizard...** (step 4), **Loudness test...** (step 7).

---

## 4. Calibrate the motors (once)

Calibration makes a 440 Hz note really sound like 440 Hz on *your* printer. You only need to do it once – Midi23D remembers the values.

Click **Calibration wizard...** in the P1S panel. The bar at the top shows the step (1 of 7) and the round number.

### Step 1 – Welcome

Shows your current values and a **formula self-test** (it must say **PASS**). Click **Next**.

![Wizard step 1](images/06_wizard_1_welcome.png)

### Step 2 – Create the calibration file

Click **Save calibration file...** and save it (for example in Downloads, or directly on the printer's microSD card).
The wizard checks the file: only X/Y moves inside the safe area, no heating, no extrusion, no buzzer.

![Wizard step 2](images/07_wizard_2_file.png)

The file homes the printer, lowers the bed 10 mm, moves the toolhead to the centre and then plays:

| When | What you hear | What you do |
|---|---|---|
| Cue tone (1.5 s) | short hum, toolhead slides left/right | click **I hear the cue tone** (step 5) |
| Motor A, 8 s | toolhead slides **front-left ↔ back-right** | measure motor A |
| Motor B, 8 s | toolhead slides **back-left ↔ front-right** | measure motor B |
| Motor A, 8 s, then motor B, 8 s | the same again | second chance to measure |

### Step 3 – Put the file on the printer

**Option 1 – microSD card (recommended)**
1. Take the microSD card out of the printer and put it in your computer.
2. Copy the calibration file to the main folder of the card.
3. Eject the card safely and put it back into the printer.
4. On the printer screen, open the microSD file list, select the file and start it.

**Option 2 – Bambu Studio:** drag the `.gcode` file into Bambu Studio. If your version offers *Print / Send* for it, send it to the P1S.

> ⚠️ Not every printer firmware / Studio version shows plain `.gcode` files. If the file does not appear, try the other option.

Tick the checklist (empty bed, door open and lid lifted, **Standard** speed mode) – **Next** unlocks when everything is ticked.

![Wizard step 3](images/08_wizard_3_printer.png)

### Step 4 – Prepare your Samsung phone

Install one of these free apps from the **Google Play Store**:

- **gStrings** – a chromatic tuner that shows the exact frequency in **Hz** (easiest).
- **Spectroid** – a spectrum analyzer; useful when the tuner jumps around.

Keep the reference at **A4 = 440 Hz**, allow microphone access, and hold the phone 10–20 cm from the printer near the top rear, never touching moving parts. Read the **Hz number** (e.g. *437.6 Hz*), not only the note name.

![Wizard step 4](images/09_wizard_4_phone.png)

If the tuner shows a strange value, click **Tuner problems?** at the bottom of the wizard:

![Tuner problems](images/10_tuner_problems.png)

Quick version:
- **~880 Hz (A5)** → the tuner caught a harmonic → type the value and press **÷2** if you are sure.
- **~220 Hz (A3)** → one octave too low → **×2** if you are sure.
- **Jumping / no note** → move the phone closer, keep *Loud motors* on, measure the second pass, or use the computer microphone.
- **Two passes differ** → use the average.

### Step 5 – Play and measure

1. Start the calibration file on the printer. Homing takes about a minute.
2. When you hear the short **cue tone**, click **I hear the cue tone – start countdown**.
3. The countdown tells you exactly what is playing: **NOW: MEASURE motor A – 6 s left**.
4. Type the two readings in **Motor A measured** and **Motor B measured**.

The line under each box shows how far the reading is from 440 Hz.

**Optional:** if your computer is near the printer, tick **Listen automatically with this computer's microphone** (or press **Listen now (PC mic)** while a motor plays) and the wizard fills in the values by itself.

![Wizard step 5](images/11_wizard_5_measure.png)

### Step 6 – Results

The wizard calculates the new values with

```
new steps/mm = steps/mm played × measured Hz ÷ 440
```

and **applies and saves them automatically**. If a motor is more than ±2 Hz away from 440 Hz, click **Start verification round 2**: save the new file, play it, measure again.

![Wizard step 6 – round 1](images/12_wizard_6_results_round1.png)

When both motors are within ±2 Hz, the calibration is finished:

![Wizard step 6 – finished](images/13_wizard_6_results_round2.png)

> The screenshots use example readings (452.6 / 431.2 Hz, then 440.6 / 439.2 Hz). Your numbers will be different.

### Step 7 – Accuracy report

A summary of every round, the final values and the final accuracy. Click **Save report...** to keep it as a text file, then **Finish**.

![Wizard step 7](images/14_wizard_7_report.png)

Back in the main window, the motor values are updated and the panel shows the calibration result:

![After calibration](images/15_after_calibration.png)

> Made a mistake? **Reset to defaults** in the wizard (or **P1S defaults** in the panel) sets both motors back to 80 and you can start again.

---

## 5. Export your song

With the song open and **Bambu Lab P1S (CoreXY)** selected, click **Export...** and save the `.gcode` file.
Midi23D reads the file back and checks it before telling you it is done:

![Export finished](images/05_export_done.png)

---

## 6. Play it on the printer

1. Make sure the **bed is empty**.
2. **Open the front door and lift the top lid** – the enclosure muffles the sound a lot.
3. Keep the printer in **Standard** speed mode (Silent / Sport / Ludicrous change the pitch).
4. Copy the `.gcode` to the microSD card (or use Bambu Studio) and start it, exactly like the calibration file.
5. The printer homes (about a minute), lowers the bed 10 mm, moves to the centre, waits 2 seconds and starts playing.
6. At the end it releases the X/Y motors and reports 100 %.

---

## 7. Too quiet?

- Keep **Loud motors** ticked.
- Open the door and lift the lid; record with the phone close to the top rear of the printer.
- Export with **Tone multiplier 2** (one octave higher): phone microphones barely pick up very low notes.
- Click **Loudness test...**, save the file and play it: you hear the same short tune 4 times, with 3 s of silence between them.
  1. printer as it is
  2. normal motor current restored
  3. \+ motor noise reduction off
  4. \+ one octave higher

  Tell which version is loudest – that shows which setting matters on your printer.

---

## 8. Troubleshooting

| Problem | What to do |
|---|---|
| The printer does not list the file on the microSD card | Try Bambu Studio (drag the `.gcode` in). Not every firmware lists plain G-code files. |
| The tuner shows ~880 Hz or ~220 Hz | Harmonic / octave: see *Tuner problems?* and use ÷2 or ×2. |
| The tuner jumps or shows nothing | Phone closer, quiet room, measure the second pass, or use the PC microphone. |
| The wizard warns about a "big change" | The reading may be a harmonic. Check it, then choose **Yes** only if you are sure. |
| Every round gives very different values | Use **Reset to defaults** and start again with the same app and phone position. |
| Notes sound too low or too high | Run the calibration wizard (again). |
| `Midi23D.exe` does not start | Make sure the `app` and `runtime` folders are next to it. Or run `java -jar Midi23D.jar` from the `dist` folder. |

---

## Where things are

| File / folder | What it is |
|---|---|
| `dist\Midi23D-windows\Midi23D.exe` | The program |
| `dist\Midi23D.jar` | The same program for `java -jar` |
| `dist\P1S_calibration.gcode` | Calibration file with the default values (80 / 80) |
| `dist\P1S_loudness_test.gcode` | Loudness test |
| `dist\Spear_of_Justice_P1S_half_speed*.gcode` | Ready-made song files (default calibration) |
| `%USERPROFILE%\.midi23d\p1s-calibration.properties` | Your saved calibration (created by the wizard) |

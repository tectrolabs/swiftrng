# SwiftRNG visualizer

A Java Swing application for looking at data from a SwiftRNG device. It needs a JDK (11 or newer) and has no other dependencies.

**Visual checks are only a sanity test. They do not prove randomness.** They can reveal gross faults such as bias, stuck bits or strong correlation. A poor or predictable generator can look perfect here: `java.util.Random` does, although its output can be predicted. For serious evaluation use suites such as NIST SP 800-22, SP 800-90B, dieharder or PractRand.

## Build and run

```bash
./build.sh run
```

`./build.sh` alone builds `build/rng-visualizer.jar`. The script uses `JAVA_HOME` if set, otherwise it looks for an installed JDK (including Homebrew's and the one bundled with Eclipse).

Reading from a device needs the `swrng` utility, and `swrawrandom` for the raw noise modes. The application looks for `swrng` in `../swrng`, then `../swrng/build`, then `/usr/local/bin`; the path can be changed in the window or with `--swrng`.

## Sources

With the device source, the model, version and serial number reported by `swrng -ld` are shown next to the **Stop** button.

| Source | What it is for |
| --- | --- |
| SwiftRNG device | Modes: `default` (software post-processing as the kit chooses for the model: SHA-256 for SwiftRNG and LE, none for Pro and Zn), `sha256`, `sha512`, `xorshift64`, `nopp` (`swrng -dpp`, for device version 1.2 or newer) and `noise0`, `noise1` (raw bytes from one noise source with `swrawrandom`, with no processing or tests). |
| Binary file | Any file, up to the byte limit. Works without a device. |
| RANDU (flawed) | The top byte of each output of an old generator whose triples fall on 15 planes. Use it to see what the 3D lag plot can reveal. |
| java.util.Random | A software generator for comparison. |
| Biased bits | Independent bits with a chosen probability of being one. |
| Sticky bits | Balanced bits that repeat the previous bit with a chosen probability. |

The last two use 0.5 for "no fault"; try 0.52 to see how small a fault each view can show.

## Views

- **Bitmap**: the most recent 147,456 bits. Look for stripes, blocks or uneven shading.
- **Histogram**: counts of the 256 byte values, with the expected count in red.
- **Byte pairs**: each pair of consecutive bytes as a point. Look for lines, grids or dense areas. It is sparse until a few hundred kilobytes have been read.
- **Running statistics**: share of one bits, mean, byte entropy, chi-square and serial correlation. The chart shows how many standard deviations the bit balance, chi-square and serial correlation are from what random data would give.

The serial correlation compares neighboring byte values, so correlation between neighboring bits barely moves it; chi-square, entropy, the histogram and the byte pairs show that instead.

The **Kaleidoscope** tab draws one mirrored pattern of petals, glass shards, curves and jeweled rings. The number of mirrors (6 to 8), the color palette and every element come from bytes read just after **Start**, and the pattern stays until the next press. **Toss** spins it into a new one made from unused bytes; it greys out when a finished read has none left. It is for looking at, not for testing: the symmetry comes from the mirrors, and even a clearly biased source can look fine there.

The **Maze walker** tab is a race between two bugs, Mint and Coral. Dots are worth 1 point and the five gems 10, and the two swirling portals lead to each other. The maze, the positions of gems and portals and every turn come from the bytes; a bug turns back only at dead ends. When the maze is cleared the higher score wins and a new maze follows. **Pause** freezes the race. Like the kaleidoscope, it is not a test.

The **Number draw** tab picks five different numbers from 1 to 69 and a bonus number from 1 to 26, using rejection sampling so that uniform bytes make every number equally likely. **Start** makes a draw and **Draw again** makes another from the following bytes. The tumbling drum, confetti and lights are decoration driven by `java.util.Random`; only the drawn numbers come from the stream. It is for fun: random picks do not change the odds, and the app is not affiliated with any lottery.

The **City** tab is an animated street: buildings, planes, cars, buses, trucks and people with balloons, umbrellas and dogs. Their number, colors, sizes and speeds come from the bytes. **Start** makes a new city and **New city** builds another from 1,000 bytes not used yet. It is not a test.

The **Night sky** tab shows twinkling stars over mountains with meteorites falling: some burn up, others strike the ground in a flash. Star and mountain positions and each meteorite's path, speed, size and fate come from the bytes. **Start** makes a sky and **New sky** another from 6,000 bytes not used yet. It is not a test.

A good source stays mostly within the red ±3 lines. It will occasionally step outside by chance, so repeat the run before drawing a conclusion. A real bias grows steadily as more data is read. The p-value is approximate; values very close to 0 or to 1 are both suspicious.

## 3D lag plot

The **3D lag plot** tab draws every run of three bytes among the most recent 8,000 as a point in a cube. Random data fills the cube as an even cloud; planes, lines or clumps point to dependence between neighboring bytes. Drag to turn it. Choose the **RANDU (flawed)** source and press **RANDU angle** to see its planes edge-on.

## Run lengths

The **Run lengths** tab counts streaks of equal bits of each length over everything read, separately for zeros and ones. Random data has about half as many runs for each extra bit of length. The upper chart shows the counts on a logarithmic scale with the expected values in red; the lower one shows the differences in standard deviations.

## Spectrum

The **Spectrum** tab shows the power spectrum of the bits, averaged over blocks of 4,096 bits. Random data gives a flat line at 1 with all frequencies inside the red limits; a repeating disturbance shows as a spike, and correlation between neighboring bits as a slope. Frequencies are in cycles per bit of the output, not in hertz. Post-processed output hides faults of the noise source, so look at the `nopp` and noise modes too.

## Autocorrelation and random walk

The **Autocorrelation** tab compares every bit with the bit 1 to 128 places earlier and shows each correlation in standard deviations. Random data stays within the red ±3.6 lines, apart from a rare chance excursion.

The **Random walk** tab steps up for each one bit and down for each zero bit. A fair walk mostly stays within three times the square root of the number of steps; bias makes it drift away steadily.

## SP 800-22 tests

The **SP 800-22** tab runs the fifteen statistical tests of NIST SP 800-22 Rev. 1a on consecutive sequences of 1,000,000 bits, with the parameters of the NIST reference software. It starts when the tab is first opened after **Start**, keeps the first 200 sequences and uses up to four processor cores. The tests usually run on well after the data has been read. **Stop** ends the read while data is arriving, and the tests carry on with what arrived; pressed after that, it ends the tests and keeps the results so far.

**Pass rule.** As NIST does, each statistic is judged on its own:

- enough of its p-values are at least 0.01 (within three standard deviations of 99%);
- from 55 sequences on, its p-values are evenly spread (uniformity p at least 0.0001).

The application adds its own rules for reaching one result per test, so results can differ from the report of NIST's reference software:

- A test with many statistics (templates, excursions, serial, cumulative sums) may have a few that fall slightly short by chance. These are excused, up to the number independent statistics would reach at a 1% risk.
- A statistic far outside chance, or a single p-value close to zero, fails any test, however many sequences there are.
- With fewer than 55 sequences only such a result fails; anything less shows **Needs more data**.

The statistics of one test are related, so check a failure of such a test again with more data.

**Data size.** **Limit (MB)** changes to 16 when you open this tab, unless you have set it yourself; press **Start** to read that much. The random excursions tests use only the sequences that qualify, often about half, so a smaller read can leave them without their uniformity check.

The Fourier transform test is known to assume an inexact variance (see [Revisiting the DFT Test in the NIST SP 800-22 Randomness Test Suite](https://scitepress.org/publishedPapers/2023/116263/pdf/index.html)), so repeat a narrow failure of that row before drawing a conclusion.

`./build.sh test` checks the SP 800-22 tests, the pass rule, the other statistics and the reading of the device list.

On the first million bits of *e*, the results match the examples in the NIST publication, except that the overlapping template and linear complexity tests use exact probabilities where the publication's examples used older or rounded ones. Passing is not proof of randomness or NIST certification. SP 800-22 tests output data; it does not measure the entropy of a noise source, which is the subject of SP 800-90B.

## Demos

The **Kaleidoscope**, **Maze walker**, **Number draw**, **City** and **Night sky** tabs are grouped under **Demos**. They are pictures and games driven by the bytes, for showing the device off rather than for checking randomness.

## Command line options

```bash
./build.sh run --file rnd.bin --start
```

Here `rnd.bin` is a file of your own in the current folder, for example one made with `swrng -dd -fn rnd.bin -nb 1000000`.

`--snapshot out.png` reads the data, saves the window as an image, prints the statistics and exits. Run with `--help` for all options.

# Jahan Net 2.3.2: Afghan Telecom reference inventory

Baseline: `0a7fee9727eacd31afa6638d292ff7be37253a02`. Afghan Telecom is the visual reference; reuse Jahan Net's own identity, assets and supported business flows. Four images of Mashal were excluded. There are 27 primary view captures and 384 reference windows, measured from the supplied 1920 × 1080 web screenshots. Crop bounds in the original are (670,87)–(1250,1040), a 580 × 953 content frame. The optional 2063 capture was not in the supplied set.

**Visual rules.** Use white surfaces, light field surface `#F3F5F9`, primary `#002CBB`, navy text `#00196B` and navigation `#3356C9`. Measured reference dimensions: 56 px header, 24 px typical form margin, 16 px home margin, 42 px common action and a 64 px floating navigation bar in the 580 px reference frame. Adapt for available space, safe areas, text scale and keyboard; do not stretch a screenshot. The supplemental audit recorded adjacent surface colors; no font point size, font license or native font identity can be established from raster images alone.

**Workflow constraints.** Neither customer nor administrator may rely on static controls or screenshot backdrops. The provided screenshots primarily establish guest/customer layouts, not every admin state. Use the same hierarchy for admin tables, finance, loading, empty and errors without inventing financial flows, sample prices as real data, or unsupported withdrawal/conversion capabilities. Test captions, digit direction, focus, safe areas and accessible labels separately from exact pixel comparisons.

The following windows identify positions and cover representative elements; they are not claims of successful Android or web rendering. Full raw images and overlays may contain personal data and must remain private and outside Git.

| Reference | Area / sample state | Windows |
|---|---|---:|
| 2039 | /auth/register / register, email populated | 11 |
| 2040 | /auth/register / register, email populated | 11 |
| 2041 | /auth / welcome | 8 |
| 2042 | /categories / loading | 5 |
| 2043 | /categories / top | 30 |
| 2044 | /categories/6/is-operator / اتصالات | 9 |
| 2045 | /categories/6/is-operator / افغان بیسیم | 9 |
| 2046 | /categories/6/is-operator / روشن | 9 |
| 2047 | /categories/6/is-operator / روشن + انتخاب نوع شارژ | 12 |
| 2048 | /categories/6/is-operator/products/6 / Roshan all | 24 |
| 2049 | /categories/6/is-operator/products/6 / guest login dialog | 27 |
| 2050 | / / with reports | 23 |
| 2051 | / / report dialog | 29 |
| 2052 | / / PIN dialog | 27 |
| 2053 | /categories / scrolled | 38 |
| 2054 | /history / empty search | 8 |
| 2055 | /menu / user menu | 15 |
| 2056 | /access / bronze current | 4 |
| 2057 | /profile / read-only | 3 |
| 2058 | /wallet/charge / charge empty | 10 |
| 2059 | /wallet/charge / charge empty | 10 |
| 2060 | /my-account?filter=creditor / creditor empty | 6 |
| 2061 | /my-account?filter=creditor / focused name / new account | 11 |
| 2062 | /transactions/withdraws/add / withdraw Toman | 8 |
| 2064 | / / without reports | 22 |
| 2065 | /wallet / wallet empty | 8 |
| 2066 | /wallet/exchange / USD → TRY | 7 |

## Reproduce the measurements

Run from the repository root, with the supplied `Screenshots.zip` and supplemental PNG/WebP files together in a private input directory. Install Pillow, NumPy and SciPy in an isolated Python environment.

```sh
python ops/reference_frames.py /private/inputs /private/output
python ops/reference_frames.py /private/inputs /private/output --renders /private/render-580x953
```

Every render supplied for comparison must be aligned to the same content bounds, state, locale, scale and fixture. Keep raw equality, masked equality and individual geometry findings separate. Different OS keyboard, device font scale and renderer may vary; a passed layout or unit test does not imply pixel parity.

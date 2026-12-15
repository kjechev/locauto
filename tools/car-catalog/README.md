# Car catalog

`app/src/main/assets/cars.tsv` is built once from open data and shipped inside the app, which never goes online.

## Sources

- 2001–2015: ADEME / UTAC, "Emissions de CO2 et de polluants des véhicules commercialisés en France",
  <https://www.data.gouv.fr/datasets/emissions-de-co2-et-de-polluants-des-vehicules-commercialises-en-france>,
  Licence Ouverte (Etalab).
- Current models (stored as year 2025, WLTP figures): ADEME Car Labelling,
  <https://data.ademe.fr/datasets/ademe-car-labelling>, Licence Ouverte 2.0.

The licence allows reuse, also inside an app, as long as the source is named. The app does that in
Settings → About.

## What is not in it

- Models sold only in 2016–2024.
- Oil grade and capacity, tank size, tire size. No free source with a usable licence was found, so they are
  left for the user to type rather than guessed.

## Format

Tab separated, no header: make, model, fuel, engine, kW, gearbox (`M`/`A`), first year, last year, combined
consumption in tenths of a litre per 100 km. Fuel is one letter per energy type the car is filled with:
`P` petrol, `D` diesel, `L` LPG, `C` CNG, `E` electric. Engine, kW, gearbox and consumption may be empty.

## Rebuilding

In an empty folder: unpack each year's file into `fr/<year>/`, save the raw CSV of the second source as
`ademe.csv`, then

    npm i xlsx@0.18.5
    node load.js
    node build.js

`load.js` reads every file into `all.json`; `build.js` cleans up names and writes the catalog.

## Original file type and name shown consistently for ingested tabular files

The file type of ingested tabular files is now shown as the type of the original (as deposited) file, e.g. "MS Excel Spreadsheet" rather than "Tab-Delimited", in the "Type" row of the file page's Metadata tab and in the version differences popup on the dataset page. The version differences popup also shows the original file name (e.g. `data.xlsx` rather than `data.tab`).

This also fixes a problem where files that were not ingested as tabular data showed no file type in the dataset page's Files tab, and a problem where pages for an older version of a dataset could show the latest name of a renamed tabular file instead of its name in that version. See #12947.

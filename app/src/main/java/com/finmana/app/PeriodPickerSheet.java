package com.finmana.app;

import android.app.Dialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.finmana.app.data.CalendarGrid;
import com.finmana.app.data.PeriodRange;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;

/** Month-paged, bank-style bottom sheet for choosing any supported finance period. */
public final class PeriodPickerSheet extends BottomSheetDialogFragment {
    private static final String ARG_REQUEST_KEY = "request_key";
    private static final String ARG_MODE = "mode";
    private static final String ARG_ANCHOR = "anchor";
    private static final String ARG_START = "start";
    private static final String ARG_END = "end";
    private static final String ARG_OFFER_ALL = "offer_all";
    private static final String ARG_OFFER_CUSTOM = "offer_custom";
    private static final long NO_DATE = Long.MIN_VALUE;

    private static final String STATE_MODE = "picker_mode";
    private static final String STATE_PAGE = "picker_page";
    private static final String STATE_MONTH = "picker_month";
    private static final String STATE_YEAR_PAGE = "picker_year_page";
    private static final String STATE_YEAR_RETURN = "picker_year_return";
    private static final String STATE_START = "picker_start";
    private static final String STATE_END = "picker_end";

    private enum Page { DAYS, MONTHS, QUARTERS, YEARS, NONE }

    private ChipGroup chipGroup;
    private View header;
    private TextView title;
    private LinearLayout weekdays;
    private PeriodMonthGridView monthGrid;
    private GridLayout selectionGrid;
    private TextView allHint;
    private TextView textStart;
    private TextView textEnd;
    private MaterialButton confirmButton;

    private String requestKey;
    private String mode = PeriodPickerResult.MONTH;
    private YearMonth displayedMonth = YearMonth.now();
    private int yearPageStart;
    private Page page = Page.MONTHS;
    private Page yearReturnPage = Page.MONTHS;
    private LocalDate selectionStart;
    private LocalDate selectionEnd;
    private boolean updatingChips;
    private final DateTimeFormatter footerFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @NonNull
    public static PeriodPickerSheet newInstance(@NonNull String requestKey, @NonNull String mode,
            @NonNull LocalDate anchor, @Nullable LocalDate rangeStart, @Nullable LocalDate rangeEnd,
            boolean offerAll, boolean offerCustom) {
        Bundle arguments = new Bundle();
        arguments.putString(ARG_REQUEST_KEY, requestKey);
        arguments.putString(ARG_MODE, mode);
        arguments.putLong(ARG_ANCHOR, anchor.toEpochDay());
        if (rangeStart != null) arguments.putLong(ARG_START, rangeStart.toEpochDay());
        if (rangeEnd != null) arguments.putLong(ARG_END, rangeEnd.toEpochDay());
        arguments.putBoolean(ARG_OFFER_ALL, offerAll);
        arguments.putBoolean(ARG_OFFER_CUSTOM, offerCustom);
        PeriodPickerSheet sheet = new PeriodPickerSheet();
        sheet.setArguments(arguments);
        return sheet;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_period_picker, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        bindViews(view);
        restoreState(savedInstanceState);
        setupWeekdays();
        setupActions();
        render();
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        return new BottomSheetDialog(requireContext(), getTheme());
    }

    @Override
    public void onStart() {
        super.onStart();
        BottomSheetDialog dialog = (BottomSheetDialog) getDialog();
        if (dialog == null) return;
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) return;
        BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    private void bindViews(@NonNull View view) {
        chipGroup = view.findViewById(R.id.chipGroupPeriodPicker);
        header = view.findViewById(R.id.periodPickerHeader);
        title = view.findViewById(R.id.textPeriodPickerTitle);
        weekdays = view.findViewById(R.id.layoutPeriodWeekdays);
        monthGrid = view.findViewById(R.id.periodMonthGrid);
        selectionGrid = view.findViewById(R.id.periodSelectionGrid);
        allHint = view.findViewById(R.id.textPeriodAllHint);
        textStart = view.findViewById(R.id.textPeriodPickerStart);
        textEnd = view.findViewById(R.id.textPeriodPickerEnd);
        confirmButton = view.findViewById(R.id.buttonPeriodPickerConfirm);
    }

    private void restoreState(@Nullable Bundle state) {
        Bundle arguments = requireArguments();
        requestKey = arguments.getString(ARG_REQUEST_KEY, "period_picker");
        boolean offerAll = arguments.getBoolean(ARG_OFFER_ALL);
        boolean offerCustom = arguments.getBoolean(ARG_OFFER_CUSTOM);
        view().findViewById(R.id.chipPeriodAll).setVisibility(offerAll ? View.VISIBLE : View.GONE);
        view().findViewById(R.id.chipPeriodCustom).setVisibility(offerCustom ? View.VISIBLE : View.GONE);

        if (state == null) {
            LocalDate anchor = LocalDate.ofEpochDay(arguments.getLong(ARG_ANCHOR,
                LocalDate.now().toEpochDay()));
            mode = sanitizeMode(arguments.getString(ARG_MODE, PeriodPickerResult.MONTH),
                offerAll, offerCustom);
            displayedMonth = YearMonth.from(anchor);
            if (PeriodPickerResult.ALL.equals(mode)) {
                selectionStart = null;
                selectionEnd = null;
            } else if (PeriodPickerResult.CUSTOM.equals(mode)) {
                selectionStart = arguments.containsKey(ARG_START)
                    ? LocalDate.ofEpochDay(arguments.getLong(ARG_START)) : null;
                selectionEnd = arguments.containsKey(ARG_END)
                    ? LocalDate.ofEpochDay(arguments.getLong(ARG_END)) : null;
                if (selectionStart != null) displayedMonth = YearMonth.from(selectionStart);
            } else {
                CalendarGrid.Range range = CalendarGrid.rangeFor(
                    PeriodRange.Period.valueOf(mode), anchor);
                selectionStart = range.start;
                selectionEnd = range.end;
            }
            page = defaultPage(mode);
        } else {
            mode = sanitizeMode(state.getString(STATE_MODE, PeriodPickerResult.MONTH),
                offerAll, offerCustom);
            displayedMonth = YearMonth.from(LocalDate.ofEpochDay(state.getLong(STATE_MONTH,
                LocalDate.now().toEpochDay())));
            yearPageStart = state.getInt(STATE_YEAR_PAGE,
                CalendarGrid.yearPageStart(displayedMonth.getYear()));
            selectionStart = epochDay(state, STATE_START);
            selectionEnd = epochDay(state, STATE_END);
            try {
                page = Page.valueOf(state.getString(STATE_PAGE, defaultPage(mode).name()));
                yearReturnPage = Page.valueOf(state.getString(STATE_YEAR_RETURN, Page.MONTHS.name()));
            } catch (IllegalArgumentException error) {
                page = defaultPage(mode);
                yearReturnPage = Page.MONTHS;
            }
        }
        if (yearPageStart == 0) yearPageStart = CalendarGrid.yearPageStart(displayedMonth.getYear());
    }

    @Nullable
    private static LocalDate epochDay(@NonNull Bundle bundle, @NonNull String key) {
        long value = bundle.getLong(key, NO_DATE);
        return value == NO_DATE ? null : LocalDate.ofEpochDay(value);
    }

    @NonNull
    private static String sanitizeMode(@NonNull String candidate, boolean offerAll,
                                       boolean offerCustom) {
        boolean valid = candidate.equals(PeriodPickerResult.DAY)
            || candidate.equals(PeriodPickerResult.WEEK)
            || candidate.equals(PeriodPickerResult.MONTH)
            || candidate.equals(PeriodPickerResult.QUARTER)
            || candidate.equals(PeriodPickerResult.YEAR)
            || (offerAll && candidate.equals(PeriodPickerResult.ALL))
            || (offerCustom && candidate.equals(PeriodPickerResult.CUSTOM));
        return valid ? candidate : PeriodPickerResult.MONTH;
    }

    @NonNull
    private View view() {
        return requireView();
    }

    @NonNull
    private static Page defaultPage(@NonNull String mode) {
        if (PeriodPickerResult.MONTH.equals(mode)) return Page.MONTHS;
        if (PeriodPickerResult.QUARTER.equals(mode)) return Page.QUARTERS;
        if (PeriodPickerResult.YEAR.equals(mode)) return Page.YEARS;
        if (PeriodPickerResult.ALL.equals(mode)) return Page.NONE;
        return Page.DAYS;
    }

    private void setupWeekdays() {
        String[] labels = getResources().getStringArray(R.array.period_weekdays);
        for (String label : labels) {
            TextView day = new TextView(requireContext());
            day.setText(label);
            day.setGravity(android.view.Gravity.CENTER);
            day.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_LabelMedium);
            day.setTextColor(MaterialColors.getColor(day,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
            weekdays.addView(day, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
    }

    private void setupActions() {
        monthGrid.setOnDateClickListener(this::onDayClick);
        title.setOnClickListener(v -> drillUp());
        view().findViewById(R.id.buttonPeriodPickerPrevious).setOnClickListener(v -> pageBy(-1));
        view().findViewById(R.id.buttonPeriodPickerNext).setOnClickListener(v -> pageBy(1));
        confirmButton.setOnClickListener(v -> confirmSelection());
        chipGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (updatingChips || checkedIds.isEmpty()) return;
            String selectedMode = modeForChip(checkedIds.get(0));
            if (!selectedMode.equals(mode)) changeMode(selectedMode);
        });
    }

    @NonNull
    private static String modeForChip(int id) {
        if (id == R.id.chipPeriodAll) return PeriodPickerResult.ALL;
        if (id == R.id.chipPeriodDay) return PeriodPickerResult.DAY;
        if (id == R.id.chipPeriodWeek) return PeriodPickerResult.WEEK;
        if (id == R.id.chipPeriodMonth) return PeriodPickerResult.MONTH;
        if (id == R.id.chipPeriodQuarter) return PeriodPickerResult.QUARTER;
        if (id == R.id.chipPeriodYear) return PeriodPickerResult.YEAR;
        return PeriodPickerResult.CUSTOM;
    }

    private int chipForMode() {
        if (PeriodPickerResult.ALL.equals(mode)) return R.id.chipPeriodAll;
        if (PeriodPickerResult.DAY.equals(mode)) return R.id.chipPeriodDay;
        if (PeriodPickerResult.WEEK.equals(mode)) return R.id.chipPeriodWeek;
        if (PeriodPickerResult.MONTH.equals(mode)) return R.id.chipPeriodMonth;
        if (PeriodPickerResult.QUARTER.equals(mode)) return R.id.chipPeriodQuarter;
        if (PeriodPickerResult.YEAR.equals(mode)) return R.id.chipPeriodYear;
        return R.id.chipPeriodCustom;
    }

    private void changeMode(@NonNull String newMode) {
        LocalDate base = selectionStart == null ? displayedMonth.atDay(1) : selectionStart;
        mode = newMode;
        displayedMonth = YearMonth.from(base);
        yearPageStart = CalendarGrid.yearPageStart(displayedMonth.getYear());
        if (PeriodPickerResult.ALL.equals(mode) || PeriodPickerResult.CUSTOM.equals(mode)) {
            selectionStart = null;
            selectionEnd = null;
        } else {
            CalendarGrid.Range range = CalendarGrid.rangeFor(PeriodRange.Period.valueOf(mode), base);
            selectionStart = range.start;
            selectionEnd = range.end;
        }
        page = defaultPage(mode);
        render();
    }

    private void drillUp() {
        if (page == Page.DAYS || page == Page.MONTHS || page == Page.QUARTERS) {
            yearReturnPage = page == Page.DAYS ? Page.MONTHS : page;
            if (page != Page.DAYS) {
                yearPageStart = CalendarGrid.yearPageStart(displayedMonth.getYear());
                page = Page.YEARS;
            } else {
                page = Page.MONTHS;
            }
            render();
        }
    }

    private void pageBy(int direction) {
        if (page == Page.DAYS) {
            displayedMonth = displayedMonth.plusMonths(direction);
        } else if (page == Page.MONTHS || page == Page.QUARTERS) {
            displayedMonth = displayedMonth.plusYears(direction);
        } else if (page == Page.YEARS) {
            yearPageStart += direction * CalendarGrid.YEARS_PER_PAGE;
        }
        render();
    }

    private void onDayClick(@NonNull LocalDate date) {
        if (PeriodPickerResult.CUSTOM.equals(mode)) {
            if (selectionStart == null || selectionEnd != null) {
                selectionStart = date;
                selectionEnd = null;
            } else {
                CalendarGrid.Range range = CalendarGrid.normalizeRange(selectionStart, date);
                selectionStart = range.start;
                selectionEnd = range.end;
            }
        } else {
            CalendarGrid.Range range = CalendarGrid.rangeFor(PeriodRange.Period.valueOf(mode), date);
            selectionStart = range.start;
            selectionEnd = range.end;
        }
        render();
    }

    private void onMonthClick(int month) {
        displayedMonth = YearMonth.of(displayedMonth.getYear(), month);
        if (PeriodPickerResult.MONTH.equals(mode)) {
            CalendarGrid.Range range = CalendarGrid.monthRange(displayedMonth);
            selectionStart = range.start;
            selectionEnd = range.end;
        } else {
            page = Page.DAYS;
        }
        render();
    }

    private void onQuarterClick(int quarter) {
        CalendarGrid.Range range = CalendarGrid.quarterRange(displayedMonth.getYear(), quarter);
        selectionStart = range.start;
        selectionEnd = range.end;
        render();
    }

    private void onYearClick(int year) {
        displayedMonth = displayedMonth.withYear(year);
        if (PeriodPickerResult.YEAR.equals(mode)) {
            CalendarGrid.Range range = CalendarGrid.yearRange(year);
            selectionStart = range.start;
            selectionEnd = range.end;
        } else {
            page = yearReturnPage == Page.QUARTERS ? Page.QUARTERS : Page.MONTHS;
        }
        render();
    }

    private void render() {
        updatingChips = true;
        chipGroup.check(chipForMode());
        updatingChips = false;

        boolean all = PeriodPickerResult.ALL.equals(mode);
        header.setVisibility(all ? View.GONE : View.VISIBLE);
        allHint.setVisibility(all ? View.VISIBLE : View.GONE);
        weekdays.setVisibility(page == Page.DAYS ? View.VISIBLE : View.GONE);
        monthGrid.setVisibility(page == Page.DAYS ? View.VISIBLE : View.GONE);
        selectionGrid.setVisibility(page == Page.MONTHS || page == Page.QUARTERS
            || page == Page.YEARS ? View.VISIBLE : View.GONE);

        if (page == Page.DAYS) {
            title.setText(getString(R.string.period_picker_month_year,
                CalendarGrid.twoDigitMonth(displayedMonth), displayedMonth.getYear()));
            monthGrid.setSelection(displayedMonth, selectionStart, selectionEnd,
                PeriodPickerResult.WEEK.equals(mode) || PeriodPickerResult.CUSTOM.equals(mode));
        } else if (page == Page.MONTHS || page == Page.QUARTERS) {
            title.setText(getString(R.string.period_picker_year, displayedMonth.getYear()));
            populateSelectionGrid();
        } else if (page == Page.YEARS) {
            title.setText(getString(R.string.period_picker_year_range, yearPageStart,
                yearPageStart + CalendarGrid.YEARS_PER_PAGE - 1));
            populateSelectionGrid();
        }
        renderFooter();
    }

    private void renderFooter() {
        String notSet = getString(R.string.period_picker_date_not_set);
        textStart.setText(selectionStart == null ? notSet : selectionStart.format(footerFormatter));
        textEnd.setText(selectionEnd == null ? notSet : selectionEnd.format(footerFormatter));
        boolean complete = PeriodPickerResult.ALL.equals(mode)
            || (selectionStart != null && selectionEnd != null);
        confirmButton.setEnabled(complete);
    }

    private void populateSelectionGrid() {
        selectionGrid.removeAllViews();
        if (page == Page.QUARTERS) {
            selectionGrid.setColumnCount(2);
            int selectedQuarter = selectionStart == null ? -1
                : CalendarGrid.quarterOfMonth(selectionStart.getMonthValue());
            for (int quarter = 1; quarter <= 4; quarter++) {
                int index = quarter - 1;
                boolean selected = selectionStart != null
                    && selectionStart.getYear() == displayedMonth.getYear() && selectedQuarter == quarter;
                final int value = quarter;
                addChoice(getString(R.string.period_picker_quarter_number, quarter), index,
                    selected, () -> onQuarterClick(value));
            }
        } else if (page == Page.MONTHS) {
            selectionGrid.setColumnCount(3);
            for (int month = 1; month <= 12; month++) {
                int index = month - 1;
                final int value = month;
                boolean selected = PeriodPickerResult.MONTH.equals(mode)
                    ? selectionStart != null && YearMonth.from(selectionStart).equals(displayedMonth)
                        && displayedMonth.getMonthValue() == month
                    : displayedMonth.getMonthValue() == month;
                addChoice(getString(R.string.period_picker_month_number, month), index,
                    selected, () -> onMonthClick(value));
            }
        } else {
            selectionGrid.setColumnCount(3);
            int selectedYear = PeriodPickerResult.YEAR.equals(mode) && selectionStart != null
                ? selectionStart.getYear() : displayedMonth.getYear();
            for (int offset = 0; offset < CalendarGrid.YEARS_PER_PAGE; offset++) {
                int year = yearPageStart + offset;
                addChoice(String.valueOf(year), offset, year == selectedYear,
                    () -> onYearClick(year));
            }
        }
    }

    private void addChoice(@NonNull String label, int index, boolean selected,
                           @NonNull Runnable action) {
        TextView choice = new TextView(requireContext());
        choice.setText(label);
        choice.setGravity(android.view.Gravity.CENTER);
        choice.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
        choice.setClickable(true);
        choice.setFocusable(true);
        choice.setOnClickListener(v -> action.run());
        int primary = MaterialColors.getColor(choice, com.google.android.material.R.attr.colorPrimary);
        int textColor = selected ? MaterialColors.getColor(choice,
            com.google.android.material.R.attr.colorOnPrimary)
            : MaterialColors.getColor(choice, com.google.android.material.R.attr.colorOnSurface);
        choice.setTextColor(textColor);
        choice.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
        GradientDrawable background = new GradientDrawable();
        background.setColor(selected ? primary
            : MaterialColors.getColor(choice, com.google.android.material.R.attr.colorSurface));
        background.setCornerRadius(28 * getResources().getDisplayMetrics().density);
        choice.setBackground(background);
        if (selected) {
            choice.setContentDescription(getString(R.string.period_picker_selected_date, label));
        }

        int columnCount = selectionGrid.getColumnCount();
        GridLayout.LayoutParams params = new GridLayout.LayoutParams();
        params.width = 0;
        params.height = Math.round(52 * getResources().getDisplayMetrics().density);
        int margin = Math.round(4 * getResources().getDisplayMetrics().density);
        params.setMargins(margin, margin, margin, margin);
        params.columnSpec = GridLayout.spec(index % columnCount, 1f);
        params.rowSpec = GridLayout.spec(index / columnCount);
        selectionGrid.addView(choice, params);
    }

    private void confirmSelection() {
        if (!confirmButton.isEnabled()) return;
        PeriodPickerResult result = new PeriodPickerResult(mode, selectionStart, selectionEnd);
        getParentFragmentManager().setFragmentResult(requestKey, result.toBundle());
        dismiss();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putString(STATE_MODE, mode);
        outState.putString(STATE_PAGE, page.name());
        outStringDates(outState);
        outState.putLong(STATE_MONTH, displayedMonth.atDay(1).toEpochDay());
        outState.putInt(STATE_YEAR_PAGE, yearPageStart);
        outState.putString(STATE_YEAR_RETURN, yearReturnPage.name());
        super.onSaveInstanceState(outState);
    }

    private void outStringDates(@NonNull Bundle outState) {
        if (selectionStart != null) outState.putLong(STATE_START, selectionStart.toEpochDay());
        if (selectionEnd != null) outState.putLong(STATE_END, selectionEnd.toEpochDay());
    }
}

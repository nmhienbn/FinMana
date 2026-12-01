package com.finmana.app;

import android.os.Bundle;
import android.os.Parcel;
import android.os.Parcelable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.os.BundleCompat;

import java.time.LocalDate;

/** Fragment Result payload containing a period mode and inclusive date endpoints. */
public final class PeriodPickerResult implements Parcelable {
    public static final String KEY = "period_picker_result";

    public static final String ALL = "ALL";
    public static final String DAY = "DAY";
    public static final String WEEK = "WEEK";
    public static final String MONTH = "MONTH";
    public static final String QUARTER = "QUARTER";
    public static final String YEAR = "YEAR";
    public static final String CUSTOM = "CUSTOM";

    private static final long NO_DATE = Long.MIN_VALUE;

    @NonNull public final String mode;
    @Nullable public final LocalDate start;
    @Nullable public final LocalDate end;

    PeriodPickerResult(@NonNull String mode, @Nullable LocalDate start, @Nullable LocalDate end) {
        this.mode = mode;
        this.start = start;
        this.end = end;
    }

    private PeriodPickerResult(@NonNull Parcel source) {
        String value = source.readString();
        mode = value == null ? MONTH : value;
        long startEpochDay = source.readLong();
        long endEpochDay = source.readLong();
        start = startEpochDay == NO_DATE ? null : LocalDate.ofEpochDay(startEpochDay);
        end = endEpochDay == NO_DATE ? null : LocalDate.ofEpochDay(endEpochDay);
    }

    @NonNull
    Bundle toBundle() {
        Bundle bundle = new Bundle();
        bundle.putParcelable(KEY, this);
        return bundle;
    }

    @Nullable
    public static PeriodPickerResult fromBundle(@NonNull Bundle bundle) {
        return BundleCompat.getParcelable(bundle, KEY, PeriodPickerResult.class);
    }

    @Override
    public void writeToParcel(@NonNull Parcel destination, int flags) {
        destination.writeString(mode);
        destination.writeLong(start == null ? NO_DATE : start.toEpochDay());
        destination.writeLong(end == null ? NO_DATE : end.toEpochDay());
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @NonNull
    public static final Creator<PeriodPickerResult> CREATOR = new Creator<PeriodPickerResult>() {
        @Override
        public PeriodPickerResult createFromParcel(Parcel source) {
            return new PeriodPickerResult(source);
        }

        @Override
        public PeriodPickerResult[] newArray(int size) {
            return new PeriodPickerResult[size];
        }
    };
}

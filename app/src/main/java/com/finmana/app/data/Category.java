package com.finmana.app.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
    tableName = "categories",
    indices = @Index(value = {"name", "typeStr"}, unique = true)
)
public class Category {
    public static final String TYPE_ALL = "ALL";

    @PrimaryKey(autoGenerate = true)
    public long id;
    @NonNull
    public String name;
    @NonNull
    public String typeStr;
    @NonNull
    public String emoji;
    @NonNull
    public String color;
    public boolean synced;

    public Category() {
        this.name = "";
        this.typeStr = TYPE_ALL;
        this.emoji = "";
        this.color = "";
        this.synced = false;
    }

    public Category(@NonNull String name) {
        this();
        this.name = name;
    }

    public Category(@NonNull String name, @NonNull TransactionType type) {
        this(name);
        this.typeStr = type.name();
    }

    @Nullable
    public TransactionType getType() {
        return TYPE_ALL.equals(typeStr) ? null : TransactionType.valueOf(typeStr);
    }

    public boolean appliesTo(TransactionType type) {
        return TYPE_ALL.equals(typeStr) || type != null && type.name().equals(typeStr);
    }
}

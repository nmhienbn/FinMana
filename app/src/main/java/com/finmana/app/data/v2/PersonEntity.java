package com.finmana.app.data.v2;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
    tableName = "people",
    indices = {
        @Index(value = "syncId", unique = true),
        @Index(value = "normalizedKey", unique = true)
    }
)
public class PersonEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;
    public String syncId;
    public String displayName;
    public String normalizedKey;
    public String aliases;
    public boolean legacyGroup;

    public PersonEntity() {
    }
}

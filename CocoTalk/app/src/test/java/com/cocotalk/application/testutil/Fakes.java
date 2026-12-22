package com.cocotalk.application.testutil;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import android.content.Context;
import com.google.android.gms.tasks.OnCompleteListener;
import com.google.android.gms.tasks.OnFailureListener;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.SnapshotMetadata;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

public final class Fakes {
    private Fakes() { }

    public static String text(int resId, Object... args) {
        return "res" + resId + Arrays.toString(args);
    }

    public static Context context() {
        return context(Context.class);
    }

    public static <T extends Context> T context(Class<T> type) {
        Map<String, FakePreferences> stores = new HashMap<>();
        return mock(type, invocation -> {
            Object[] args = invocation.getArguments();
            switch (invocation.getMethod().getName()) {
                case "getApplicationContext":
                    return invocation.getMock();
                case "getSharedPreferences":
                    return stores.computeIfAbsent(String.valueOf(args[0]), key -> new FakePreferences());
                case "getString":
                    return text((Integer) args[0], Arrays.copyOfRange(args, 1, args.length));
                default:
                    return RETURNS_DEFAULTS.answer(invocation);
            }
        });
    }

    @SuppressWarnings("unchecked")
    public static <T> Task<T> success(T value) {
        return (Task<T>) mock(Task.class, invocation -> {
            Object[] args = invocation.getArguments();
            switch (invocation.getMethod().getName()) {
                case "addOnSuccessListener":
                    ((OnSuccessListener<T>) args[args.length - 1]).onSuccess(value);
                    return invocation.getMock();
                case "addOnCompleteListener":
                    ((OnCompleteListener<T>) args[args.length - 1]).onComplete((Task<T>) invocation.getMock());
                    return invocation.getMock();
                case "addOnFailureListener":
                    return invocation.getMock();
                case "isSuccessful":
                case "isComplete":
                    return true;
                case "getResult":
                    return value;
                default:
                    return RETURNS_DEFAULTS.answer(invocation);
            }
        });
    }

    @SuppressWarnings("unchecked")
    public static <T> Task<T> failure(Exception error) {
        return (Task<T>) mock(Task.class, invocation -> {
            Object[] args = invocation.getArguments();
            switch (invocation.getMethod().getName()) {
                case "addOnFailureListener":
                    ((OnFailureListener) args[args.length - 1]).onFailure(error);
                    return invocation.getMock();
                case "addOnCompleteListener":
                    ((OnCompleteListener<T>) args[args.length - 1]).onComplete((Task<T>) invocation.getMock());
                    return invocation.getMock();
                case "addOnSuccessListener":
                    return invocation.getMock();
                case "isComplete":
                    return true;
                case "getException":
                    return error;
                default:
                    return RETURNS_DEFAULTS.answer(invocation);
            }
        });
    }

    public static DocumentSnapshot document(String id, Map<String, Object> data) {
        return document(id, data, false);
    }

    public static DocumentSnapshot document(String id, Map<String, Object> data, boolean pending) {
        SnapshotMetadata metadata = mock(SnapshotMetadata.class);
        when(metadata.hasPendingWrites()).thenReturn(pending);
        return mock(DocumentSnapshot.class, invocation -> {
            Object[] args = invocation.getArguments();
            Object value = args.length > 0 && data != null ? data.get(String.valueOf(args[0])) : null;
            switch (invocation.getMethod().getName()) {
                case "getId":
                    return id;
                case "exists":
                    return data != null;
                case "getMetadata":
                    return metadata;
                case "get":
                case "getString":
                case "getBoolean":
                    return value;
                case "getLong":
                    return value != null ? ((Number) value).longValue() : null;
                case "getDouble":
                    return value != null ? ((Number) value).doubleValue() : null;
                default:
                    return RETURNS_DEFAULTS.answer(invocation);
            }
        });
    }

    public static QuerySnapshot query(DocumentSnapshot... documents) {
        QuerySnapshot snapshot = mock(QuerySnapshot.class);
        when(snapshot.getDocuments()).thenReturn(Arrays.asList(documents));
        when(snapshot.isEmpty()).thenReturn(documents.length == 0);
        return snapshot;
    }
}

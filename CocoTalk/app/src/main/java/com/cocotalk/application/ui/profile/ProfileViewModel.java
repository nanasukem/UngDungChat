package com.cocotalk.application.ui.profile;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.cocotalk.application.CloudinaryManager;
import com.cocotalk.application.R;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.UserRepo;
import com.google.firebase.firestore.ListenerRegistration;

public class ProfileViewModel extends ViewModel {

    private final UserRepo userRepo = new UserRepo();

    private final MutableLiveData<User> currentUser = new MutableLiveData<>();
    private final MutableLiveData<Boolean> isLoading = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> isCoverLoading = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> saveSuccess = new MutableLiveData<>(false);
    private final MutableLiveData<Integer> toastMessageRes = new MutableLiveData<>();
    private final MutableLiveData<String> errorMessage = new MutableLiveData<>();

    private ListenerRegistration userListener;
    private String listeningUid;

    public LiveData<User> getCurrentUser() { return currentUser; }
    public LiveData<Boolean> getIsLoading() { return isLoading; }
    public LiveData<Boolean> getIsCoverLoading() { return isCoverLoading; }
    public LiveData<Boolean> getSaveSuccess() { return saveSuccess; }
    public LiveData<Integer> getToastMessageRes() { return toastMessageRes; }
    public LiveData<String> getErrorMessage() { return errorMessage; }

    public void startListening(@NonNull String uid) {
        if (userListener != null && uid.equals(listeningUid)) {
            return;
        }
        stopListening();
        listeningUid = uid;
        userListener = userRepo.listenUser(uid, new UserRepo.UserCallback() {
            @Override
            public void onResult(@Nullable User user) {
                if (user != null) {
                    currentUser.postValue(user);
                }
            }

            @Override
            public void onError(String message) {
                errorMessage.postValue(message);
            }
        });
    }

    public void uploadAndSaveAvatar(@NonNull Context context,
                                    @NonNull String uid,
                                    @NonNull Uri imageUri) {
        isLoading.postValue(true);
        CloudinaryManager.init(context.getApplicationContext());
        CloudinaryManager.uploadImage(imageUri, new CloudinaryManager.UploadListener() {
            @Override
            public void onSuccess(String url) {
                userRepo.updateAvatarUrl(uid, url, new UserRepo.CompleteCallback() {
                    @Override
                    public void onSuccess() {
                        isLoading.postValue(false);
                        toastMessageRes.postValue(R.string.msg_avatar_updated);
                    }

                    @Override
                    public void onError(String message) {
                        isLoading.postValue(false);
                        errorMessage.postValue(message);
                    }
                });
            }

            @Override
            public void onError(String error) {
                isLoading.postValue(false);
                errorMessage.postValue(error);
            }
        });
    }

    public void removeAvatar(@NonNull String uid) {
        isLoading.postValue(true);
        userRepo.updateAvatarUrl(uid, "", new UserRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                isLoading.postValue(false);
                toastMessageRes.postValue(R.string.msg_avatar_removed);
            }

            @Override
            public void onError(String message) {
                isLoading.postValue(false);
                errorMessage.postValue(message);
            }
        });
    }

    public void uploadAndSaveCover(@NonNull Context context,
                                   @NonNull String uid,
                                   @NonNull Uri imageUri) {
        isCoverLoading.postValue(true);
        CloudinaryManager.init(context.getApplicationContext());
        CloudinaryManager.uploadImage(imageUri, new CloudinaryManager.UploadListener() {
            @Override
            public void onSuccess(String url) {
                userRepo.updateCoverUrl(uid, url, new UserRepo.CompleteCallback() {
                    @Override
                    public void onSuccess() {
                        isCoverLoading.postValue(false);
                        toastMessageRes.postValue(R.string.msg_cover_updated);
                    }

                    @Override
                    public void onError(String message) {
                        isCoverLoading.postValue(false);
                        errorMessage.postValue(message);
                    }
                });
            }

            @Override
            public void onError(String error) {
                isCoverLoading.postValue(false);
                errorMessage.postValue(error);
            }
        });
    }

    public void removeCover(@NonNull String uid) {
        isCoverLoading.postValue(true);
        userRepo.updateCoverUrl(uid, "", new UserRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                isCoverLoading.postValue(false);
                toastMessageRes.postValue(R.string.msg_cover_removed);
            }

            @Override
            public void onError(String message) {
                isCoverLoading.postValue(false);
                errorMessage.postValue(message);
            }
        });
    }

    public void saveProfile(@NonNull Context context,
                            @NonNull String uid,
                            @NonNull String displayName,
                            @Nullable String bio,
                            @Nullable Uri newAvatarUri,
                            boolean removeAvatar) {
        isLoading.postValue(true);

        if (newAvatarUri != null) {
            CloudinaryManager.init(context.getApplicationContext());
            CloudinaryManager.uploadImage(newAvatarUri, new CloudinaryManager.UploadListener() {
                @Override
                public void onSuccess(String url) {
                    commitProfileUpdate(uid, displayName, bio, url);
                }

                @Override
                public void onError(String error) {
                    isLoading.postValue(false);
                    errorMessage.postValue(error);
                }
            });
        } else {
            String avatarToSave = removeAvatar ? "" : null;
            commitProfileUpdate(uid, displayName, bio, avatarToSave);
        }
    }

    private void commitProfileUpdate(@NonNull String uid,
                                     @NonNull String displayName,
                                     @Nullable String bio,
                                     @Nullable String avatarUrl) {
        userRepo.updateUserProfile(uid, displayName, bio, avatarUrl, new UserRepo.CompleteCallback() {
            @Override
            public void onSuccess() {
                isLoading.postValue(false);
                saveSuccess.postValue(true);
            }

            @Override
            public void onError(String message) {
                isLoading.postValue(false);
                errorMessage.postValue(message);
            }
        });
    }

    public void clearToast() {
        toastMessageRes.setValue(null);
    }

    public void clearError() {
        errorMessage.setValue(null);
    }

    private void stopListening() {
        if (userListener != null) {
            userListener.remove();
            userListener = null;
        }
        listeningUid = null;
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        stopListening();
    }
}

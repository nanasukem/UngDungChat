package com.cocotalk.application.ui.main;

import android.content.Context;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import com.cocotalk.application.R;
import com.cocotalk.application.databinding.ActivityMainBinding;
import com.cocotalk.application.ui.contacts.ContactsFragment;
import com.cocotalk.application.ui.conversations.ConversationsFragment;
import com.cocotalk.application.ui.profile.ProfileFragment;
import com.cocotalk.application.utils.LocaleHelper;
import com.cocotalk.application.ZegoCallManager;
import com.cocotalk.application.data.model.User;
import com.cocotalk.application.data.repository.AuthRepo;
import com.cocotalk.application.data.repository.UserRepo;
import com.google.firebase.auth.FirebaseUser;

public class MainActivity extends AppCompatActivity {
    private ActivityMainBinding binding;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        initializeZegoCall();

        if (savedInstanceState == null) {
            loadFragment(new ConversationsFragment());
        }

        binding.bottomNavigation.setOnItemSelectedListener(item -> {
            Fragment selectedFragment = null;
            int id = item.getItemId();
            if (id == R.id.nav_conversations) {
                selectedFragment = new ConversationsFragment();
            } else if (id == R.id.nav_contacts) {
                selectedFragment = new ContactsFragment();
            } else if (id == R.id.nav_profile) {
                selectedFragment = new ProfileFragment();
            }

            if (selectedFragment != null) {
                loadFragment(selectedFragment);
                return true;
            }
            return false;
        });
    }

    private void loadFragment(Fragment fragment) {
        getSupportFragmentManager()
                .beginTransaction()
                .replace(R.id.fragmentContainer, fragment)
                .commit();
    }

    private void initializeZegoCall() {

        FirebaseUser firebaseUser =
                new AuthRepo().getCurrentUser();

        if (firebaseUser == null) {
            return;
        }

        String uid = firebaseUser.getUid();

        new UserRepo().getUserByUid(uid, new UserRepo.UserCallback() {

            @Override
            public void onResult(User user) {

                if (user == null || isFinishing() || isDestroyed()) {
                    return;
                }

                String displayName = user.getDisplayName();

                if (displayName == null || displayName.trim().isEmpty()) {
                    displayName = uid;
                }

                ZegoCallManager.init(uid, displayName);
            }

            @Override
            public void onError(String message) {
                android.util.Log.e(
                        "MainActivity",
                        "Cannot load user for ZEGOCLOUD: " + message
                );
            }
        });
    }
}
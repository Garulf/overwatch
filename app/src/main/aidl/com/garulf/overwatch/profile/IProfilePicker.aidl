package com.garulf.overwatch.profile;

import com.garulf.overwatch.profile.IUserSwitchCallback;

interface IProfilePicker {
    String directory();
    long select(String profileId, String pin, IUserSwitchCallback callback);
    boolean prepareHome(in @nullable int[] previousRemotes);
    String exchange(String request);
}

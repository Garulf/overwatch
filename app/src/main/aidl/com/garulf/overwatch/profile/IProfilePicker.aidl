package com.garulf.overwatch.profile;

interface IProfilePicker {
    String directory();
    long select(String profileId, String pin);
    boolean prepareHome();
    String exchange(String request);
}

package Door {
    attribute def Open;
    attribute def Close;
    attribute def Lock;
    state def DoorStates {
        entry; then shut;
        state shut;
        state opened;
        state locked;
        transition first shut accept Open then opened;
        transition first opened accept Close then shut;
        transition first shut accept Lock then locked;
    }
}

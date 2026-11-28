package Lighting {
    attribute def SwitchOn;
    attribute def SwitchOff;
    attribute def Dim;

    state def LampStates {
        doc /* States of a dimmable lamp. */
        entry; then off;
        state off;
        state on;
        state dimmed;
        transition first off accept SwitchOn then on;
        transition first on accept SwitchOff then off;
        transition dim first on accept Dim then dimmed;
        transition first dimmed accept SwitchOff then off;
    }
}

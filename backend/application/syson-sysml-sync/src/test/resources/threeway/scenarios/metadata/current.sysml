package Safety {
    private import ScalarValues::*;
    metadata def Criticality {
        attribute level : Integer;
    }
    part def Brake {
        @Criticality { level = 2; }
    }
    part def Horn;
    part def Light {
        @Criticality { level = 1; }
    }
}

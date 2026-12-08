package Safety {
    private import ScalarValues::*;
    metadata def Criticality {
        attribute level : Integer;
    }
    part def Brake {
        @Criticality { level = 3; }
    }
    part def Horn {
        @Criticality { level = 0; }
    }
    part def Light {
        @Criticality { level = 1; }
    }
}

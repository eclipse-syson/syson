// Copyright (c) 2026 Obeo.
// SPDX-License-Identifier: EPL-2.0

package Example {
    private import ScalarValues::*;
    part def PD1 {
        attribute attr1_1 default = 2;
        attribute attr1_2 = attr1_1 * 2;
        part partPD2 : PD2;
        part partPD3 : PD3;
    }
    part def PD2 {
        attribute attr2_1 : String default = "value21";
    }
    part def PD3 {
        attribute attr3_1 : String default = "value31";
        variation part variantPart : AbstractVariant {
            variant part var1 : Var1;
            variant part var2 : Var2;
        }
        action a1 : A1;
        action a2 : A2;
        action a12 : A1, A2;
    }

    action def A1 {
        in attribute p1;
        in attribute p2;
        out attribute p3;
    }

    action def A2 {
        in attribute p11;
        in attribute p12;
    }
    enum def EnumerationDefinition {
        enum enum1;
        enum enum2;
    }
    part def AbstractVariant {
        attribute commonAttr : EnumerationDefinition default = EnumerationDefinition::enum1;
    }
    part def Var1 :> AbstractVariant {
        attribute attrVar1;
    }
    part def Var2 :> AbstractVariant {
        attribute attr1Var2;
        attribute attr2Var2;
    }

    part part1 : PD1 {
        part :>> partPD3 {
            part :>> variantPart :> PD3::variantPart::var1 {
                attribute :>> attrVar1 = 10;
            }
        }
    }
    part part2 : PD1 {
        attribute :>> attr1_1 = 8;
        part :>> partPD2 {
            attribute :>> attr2_1 = "value21Part2";
        }
        part :>> partPD3 {
            attribute :>> attr3_1 = "value31Part2";
            part :>> variantPart :> PD3::variantPart::var2 {
                attribute :>> commonAttr = EnumerationDefinition::enum2;
                attribute :>> attr1Var2 = 20;
                attribute :>> attr2Var2 = 30;
            }
        }
    }

    part part3 : PD1;
} // package Example

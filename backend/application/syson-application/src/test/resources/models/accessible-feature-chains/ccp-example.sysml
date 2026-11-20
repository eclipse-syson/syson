// Copyright (c) 2026 Obeo.
// SPDX-License-Identifier: EPL-2.0

package Package1 {
    ref view view1 : StandardViewDefinitions::GeneralView;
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
            in ref port p1 {
                attribute p1a1;
            }
            in ref port p2 {
                attribute p2a1;
            }
            out ref port p3 {
                attribute p3a1;
            }
        }

        action def A2 {
            in ref port p11 {
                attribute p12a1;
            }
            in ref port p12 {
                attribute p12a1;
            }
        }
        enum def EnumerationDefinition {
            enum enum1;
            enum enum2;
        }
        part def AbstractVariant {
            attribute commonAttr : EnumerationDefinition default = commonAttr::enum1;
        }
        part def Var1 :> AbstractVariant {
            attribute attrVar1;
        }
        part def Var2 :> AbstractVariant {
            attribute attr1Var2;
            attribute attr2Var2;
        }

        ref part part1 : PD1 {
            part :>> partPD3 {
                part :>> variantPart :> PD3::variantPart::var1 {
                    attribute :>> attrVar1 = 10;
                }
            }
        }
        ref part part2 : PD1 {
            attribute :>> attr1_1 = 8;
            part :>> partPD2 {
                attribute :>> attr2_1 = "value21Part2";
            }
            part :>> partPD3 {
                :>> attr3_1 = "value31Part2";
                part :>> variantPart :> PD3::variantPart::var2 {
                    attribute :>> commonAttr = commonAttr::enum2;
                    attribute :>> attr1Var2 = 20;
                    attribute :>> attr2Var2 = 30;
                }
            }
        }

        ref part part3 : PD1 {
            part :>> partPD3 {
                action :>> a1 {
                    in ref port;
                    in ref port {
                        attribute :>> p2a1;
                    }
                    out ref port {
                        attribute :>> p3a1;
                    }
                }
            }
        }
        ref view view1 : StandardViewDefinitions::GeneralView {
            expose part3;
            expose part3::partPD3::**;
        }
    }
}

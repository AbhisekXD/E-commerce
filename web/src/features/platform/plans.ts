import type { Plan } from "@/shared/api/types";

export const plans: Record<Plan, string> = { BASIC: "Basic", PRO: "Pro", ENTERPRISE: "Enterprise" };
export const planLabel = (p: Plan) => plans[p];

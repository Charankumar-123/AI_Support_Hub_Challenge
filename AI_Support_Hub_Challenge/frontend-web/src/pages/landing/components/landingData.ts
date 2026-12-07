export type IndustryKey = 'ECOMMERCE' | 'HOSPITALITY' | 'HEALTHCARE' | 'ITSM';

export interface IndustrySolution {
  name: string;
  subtitle: string;
  customerQuestion: string;
  verificationStep: string;
  completedAction: string;
  businessImpact: string;
  automatedWorkflows: string[];
  humanEscalationRule: string;
}

export interface LandingPlanCardModel {
  code: string;
  name: string;
  badge: string | null;
  monthlyPaise: number;
  annualPaise: number;
  usd: number;
  credits: number;
  seats: number;
  highlights: string[];
}

export const INDUSTRY_SOLUTIONS: Record<IndustryKey, IndustrySolution> = {
  ECOMMERCE: {
    name: 'E-Commerce & Retail',
    subtitle: 'Resolve order changes, cancellations, address updates, and refund checks 24/7.',
    customerQuestion:
      '“Hi, I ordered the wrong size on order #ORD-8492 ten minutes ago. Can you cancel it and refund my card?”',
    verificationStep: 'Verified caller via 4-digit SMS code sent to registered mobile number.',
    completedAction:
      'Order #ORD-8492 cancelled in your Order Management System. Refund of ₹1,450 initiated to original payment method.',
    businessImpact: 'Up to 74% fewer repetitive order-status and cancellation tickets.',
    automatedWorkflows: [
      'Live shipment tracking & delivery ETA lookups',
      'Eligible order cancellations with instant refund initiation',
      'Delivery address updates prior to warehouse dispatch',
      'Return pickup scheduling & replacement requests',
    ],
    humanEscalationRule:
      'High-value refund exceptions or post-return-window disputes are summarized and routed to a human supervisor for 1-click approval.',
  },
  HOSPITALITY: {
    name: 'Hotels & Hospitality',
    subtitle: 'Instant guest concierge across room phones, WhatsApp, and web chat.',
    customerQuestion:
      '“I’m in Room 804. Could we get two extra towels and request a 2 PM late checkout tomorrow?”',
    verificationStep: 'Verified guest reservation #BK-2091 for Suite 804.',
    completedAction:
      'Housekeeping task dispatched for Room 804 (ETA 12 mins) and late checkout confirmed in your Property Management System.',
    businessImpact: '3x faster guest request fulfillment with zero front-desk phone hold times.',
    automatedWorkflows: [
      'In-room dining & amenity ordering directly into hotel POS',
      'Housekeeping & maintenance task dispatch with live room routing',
      'Reservation lookup, invoice requests & late-checkout eligibility',
      'Pre-arrival FAQ & airport transfer coordination',
    ],
    humanEscalationRule:
      'Guest complaints or billing adjustments immediately alert the duty manager with full call/chat transcript.',
  },
  HEALTHCARE: {
    name: 'Hospitals & Clinics',
    subtitle: 'Streamline patient appointment scheduling and lab status inquiries safely.',
    customerQuestion:
      '“I need to move my cardiology appointment with Dr. Rao tomorrow to Friday afternoon.”',
    verificationStep: 'Verified patient identity via date of birth and 4-digit phone verification code.',
    completedAction:
      'Appointment rescheduled in Hospital Information System to Friday, 3:30 PM. SMS confirmation sent to patient.',
    businessImpact: '65% reduction in call-center queue abandonment during peak morning hours.',
    automatedWorkflows: [
      'Patient appointment booking, rescheduling & cancellation',
      'Diagnostic & lab report readiness status checks',
      'Department timings, doctor availability & preparation instructions',
      'Patient portal login & billing desk routing',
    ],
    humanEscalationRule:
      'Strict Clinical Guardrail: The assistant never provides medical advice or diagnoses; any clinical question is transferred immediately to hospital staff.',
  },
  ITSM: {
    name: 'Enterprise IT & Operations',
    subtitle: 'Eliminate L1 helpdesk bottlenecks for employee account unlocks and access requests.',
    customerQuestion:
      '“I’m locked out of my corporate account before a client call and need a password reset.”',
    verificationStep: 'Verified employee identity via registered mobile OTP and employee ID.',
    completedAction:
      'Account unlocked in corporate directory and temporary reset link delivered to verified device.',
    businessImpact: 'Resolves routine L1 IT tickets in under 30 seconds instead of 4-hour SLA queues.',
    automatedWorkflows: [
      'Self-service account unlock & password reset workflows',
      'Software license & module access approval routing',
      'System outage status updates & incident ticket logging',
      'Automated L2/L3 engineering queue assignment with diagnostics',
    ],
    humanEscalationRule:
      'Production security incidents or privileged access requests require manager approval before execution.',
  },
};

export const FALLBACK_PRICING_PLANS: LandingPlanCardModel[] = [
  {
    code: 'STARTER',
    name: 'Starter Plan',
    badge: null,
    monthlyPaise: 499900,
    annualPaise: 4999000,
    usd: 59,
    credits: 10000,
    seats: 5,
    highlights: [
      '10,000 Support Credits included every month',
      'Up to 5 Human Support Agent Seats',
      'Web & Mobile Customer Chat Widget',
      'Knowledge Base Instant Answers',
      'Automated Order & Booking Actions',
      'Ticket Queue & SLA Timers',
    ],
  },
  {
    code: 'GROWTH',
    name: 'Growth Plan',
    badge: 'Most Popular',
    monthlyPaise: 1499900,
    annualPaise: 14999000,
    usd: 179,
    credits: 40000,
    seats: 25,
    highlights: [
      '40,000 Support Credits included every month',
      'Up to 25 Human Support Agent Seats',
      '24/7 Automated Phone & In-App Voice Support',
      'Phone OTP & Caller Identity Verification',
      'Private On-Premises Software Connector',
      'Multi-Step Automated Workflows & Alerts',
    ],
  },
  {
    code: 'ENTERPRISE',
    name: 'Enterprise Plan',
    badge: 'For Large & Regulated Teams',
    monthlyPaise: 3999900,
    annualPaise: 39999000,
    usd: 479,
    credits: 125000,
    seats: 100,
    highlights: [
      '125,000 Support Credits included every month',
      'Up to 100 Human Support Agent Seats',
      'Dedicated Data Isolation for Regulated Industries',
      'Use Your Own AI Model Keys (80% lower credit rate)',
      'Supervisor High-Risk Action Approval Console',
      'Full Compliance & Audit Trail Exports',
    ],
  },
];

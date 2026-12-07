export interface OfferingRow {
  name: string;
  startingRate: string;
  details: string;
}

export interface GuidedAiFormState {
  industryType: string;
  businessName: string;
  city: string;
  supportPhone: string;
  supportEmail: string;
  currency: string;
  personaTone: string;
  // Hospitality / Operations specifics
  totalRoomsOrUnits: string;
  checkInOrOpenTime: string;
  checkOutOrCloseTime: string;
  freeCancelHours: string;
  offerings: OfferingRow[];
  selectedAmenities: string[];
  extraNotes: string;
  // Guardrail toggles (plain English -> compiled into System Instructions)
  strictKbGrounding: boolean;
  requireOtpForChanges: boolean;
  supervisorThreshold: string;
  instantHumanHandoff: boolean;
  noCardDataOverVoice: boolean;
}

export interface CompiledKnowledgeDoc {
  title: string;
  sourceType: 'POLICY_DOC' | 'FAQ' | 'SOP' | 'MARKDOWN';
  visibilityScope: 'PUBLIC_CUSTOMER' | 'INTERNAL_AGENT_ONLY';
  content: string;
}

export interface CompiledAiBundle {
  personaTone: string;
  systemInstructions: string;
  documents: CompiledKnowledgeDoc[];
}

export const HOSPITALITY_AMENITIES = [
  'Complimentary High-Speed Wi-Fi',
  '24-Hour Room Service',
  'All-Day Dining Restaurant',
  'Swimming Pool',
  'Fitness Center',
  'Spa & Wellness',
  'Airport Pickup & Drop-Off',
  'On-Site Parking',
  'Conference & Banquet Halls',
];

export const GENERAL_HIGHLIGHTS = [
  '24/7 Customer Support',
  'Real-Time Order & Ticket Tracking',
  'Instant Cancellation & Rescheduling',
  'Priority Escalation for Urgent Issues',
  'Multi-Channel Support (Voice, Chat, WhatsApp, Email)',
];

export function createDefaultGuidedState(
  businessName: string,
  industryType: string
): GuidedAiFormState {
  const normalizedIndustry = industryType.toUpperCase() || 'GENERAL';
  const isHospitality = normalizedIndustry === 'HOSPITALITY';
  return {
    industryType: normalizedIndustry,
    businessName: businessName || 'Our Organization',
    city: '',
    supportPhone: '',
    supportEmail: `support@${(businessName || 'company').toLowerCase().replace(/[^a-z0-9]/g, '')}.com`,
    currency: '$',
    personaTone: isHospitality ? 'Warm, Polished Hospitality Concierge' : 'Friendly, Professional Support Specialist',
    totalRoomsOrUnits: isHospitality ? '48' : '',
    checkInOrOpenTime: isHospitality ? '2:00 PM' : '9:00 AM',
    checkOutOrCloseTime: isHospitality ? '11:00 AM' : '6:00 PM',
    freeCancelHours: '24',
    offerings: isHospitality
      ? [
          { name: 'Standard Room', startingRate: '120', details: 'Queen or twin bed, city view, up to 2 adults' },
          { name: 'Executive Suite', startingRate: '220', details: 'Separate living area, complimentary breakfast & lounge access' },
        ]
      : [
          { name: 'Standard Plan / Service', startingRate: '49', details: 'Core service package with standard turnaround' },
          { name: 'Priority / Pro Service', startingRate: '149', details: 'Expedited handling and dedicated support specialist' },
        ],
    selectedAmenities: isHospitality
      ? ['Complimentary High-Speed Wi-Fi', '24-Hour Room Service', 'All-Day Dining Restaurant', 'Airport Pickup & Drop-Off']
      : ['24/7 Customer Support', 'Real-Time Request & Ticket Tracking', 'Priority Escalation for Urgent Issues'],
    extraNotes: '',
    strictKbGrounding: true,
    requireOtpForChanges: true,
    supervisorThreshold: '500',
    instantHumanHandoff: true,
    noCardDataOverVoice: true,
  };
}

export function compileGuidedAiBundle(form: GuidedAiFormState): CompiledAiBundle {
  const isHospitality = form.industryType === 'HOSPITALITY';
  const roleLabel = isHospitality
    ? `warm, polished front-desk concierge for ${form.businessName} in ${form.city}`
    : `friendly, knowledgeable customer support specialist for ${form.businessName} (${form.city})`;

  const rules: string[] = [
    `You are the ${roleLabel}.`,
    '',
    'BRAND VOICE & SPEAKING STYLE:',
    '- Always speak in first person on behalf of the organization using "we", "our", and "us".',
    '- Never say "As an AI", "I am a language model", or "I don\'t have a physical presence".',
    '- Keep voice responses crisp and natural: 1 to 2 short sentences (under 30 words) unless the customer asks for a detailed breakdown.',
    '- Do not use markdown formatting, bullet points, or asterisks when answering.',
    '- Only acknowledge a pause if the customer explicitly asks you to wait; otherwise answer their question directly without repeating filler phrases.',
    '- If a spoken sentence sounds garbled or unclear, briefly ask them to repeat it without guessing or inventing alerts.',
    '- Never claim you are checking a live database unless an actual system action was executed.',
  ];

  rules.push('', 'KNOWLEDGE & POLICY GUARDRAILS:');
  if (form.strictKbGrounding) {
    rules.push(
      '- Answer strictly using our verified Knowledge Base facts. Never invent prices, room counts, availability, or policies not listed there.',
      '- If a detail is not in our Knowledge Base, politely offer to have our team confirm it right away.'
    );
  }
  if (form.requireOtpForChanges) {
    rules.push(
      '- General questions require no verification. Before cancelling, rescheduling, or modifying an order or booking, require quick OTP identity verification.'
    );
  }
  if (form.supervisorThreshold.trim()) {
    rules.push(
      `- Route refund exceptions, fee waivers, or compensation above ${form.currency}${form.supervisorThreshold} to Supervisor Approval.`
    );
  }
  if (form.instantHumanHandoff) {
    rules.push(
      '- Whenever a customer asks to speak with a human agent, manager, or specialist, immediately create a support ticket and confirm someone will follow up shortly.'
    );
  }
  if (form.noCardDataOverVoice) {
    rules.push(
      '- Never ask customers to read out full credit card numbers, CVV codes, or passwords over voice or chat.'
    );
  }

  const offeringsText = form.offerings
    .filter((o) => o.name.trim())
    .map(
      (o) =>
        `${o.name.trim()} starts at ${form.currency}${o.startingRate.trim() || 'standard rate'}${
          isHospitality ? ' per night plus taxes' : ''
        }. ${o.details.trim()}`
    )
    .join('\n\n');

  const amenitiesList = form.selectedAmenities.length
    ? form.selectedAmenities.join(', ')
    : 'standard guest and customer support services';

  const documents: CompiledKnowledgeDoc[] = isHospitality
    ? [
        {
          title: 'Property Overview & Contact Information',
          sourceType: 'POLICY_DOC',
          visibilityScope: 'PUBLIC_CUSTOMER',
          content: `${form.businessName} is located in ${form.city} and features a total of ${form.totalRoomsOrUnits} guest rooms and suites.\n\nOur front desk operates 24 hours a day, 7 days a week. Guests can reach us by phone at ${form.supportPhone} or by email at ${form.supportEmail}.`,
        },
        {
          title: 'Room Categories & Standard Rates',
          sourceType: 'FAQ',
          visibilityScope: 'PUBLIC_CUSTOMER',
          content: `We offer ${form.totalRoomsOrUnits} guest rooms across our room categories.\n\n${offeringsText || 'Please contact our reservations desk for current room categories and rates.'}`,
        },
        {
          title: 'Check-In, Check-Out & Guest Policy',
          sourceType: 'POLICY_DOC',
          visibilityScope: 'PUBLIC_CUSTOMER',
          content: `Standard check-in time at ${form.businessName} is ${form.checkInOrOpenTime} and standard check-out time is ${form.checkOutOrCloseTime}. A valid government-issued photo ID or passport is required at check-in.\n\nEarly check-in and late check-out are subject to room availability. Complimentary luggage storage is always available at our concierge desk.`,
        },
        {
          title: 'Amenities & Guest Services',
          sourceType: 'FAQ',
          visibilityScope: 'PUBLIC_CUSTOMER',
          content: `At ${form.businessName}, guests enjoy ${amenitiesList}.${
            form.extraNotes.trim() ? `\n\n${form.extraNotes.trim()}` : ''
          }`,
        },
        {
          title: 'Cancellation, Modification & Refund Policy',
          sourceType: 'POLICY_DOC',
          visibilityScope: 'PUBLIC_CUSTOMER',
          content: `Flexible bookings can be cancelled or modified free of charge up to ${form.freeCancelHours} hours before check-in. Cancellations within ${form.freeCancelHours} hours of check-in or no-shows may incur a first-night charge.\n\nApproved refunds are processed back to the original payment method within 5 to 7 business days after OTP verification.`,
        },
        {
          title: 'Internal SOP: Escalation & Refund Approval Matrix',
          sourceType: 'SOP',
          visibilityScope: 'INTERNAL_AGENT_ONLY',
          content: `Front-desk staff may approve routine courtesy adjustments up to ${form.currency}${form.supervisorThreshold}. Any refund exception or fee waiver above ${form.currency}${form.supervisorThreshold} must be routed to the Supervisor Approvals queue before confirming with the guest.`,
        },
      ]
    : [
        {
          title: 'Organization Overview & Contact Hours',
          sourceType: 'POLICY_DOC',
          visibilityScope: 'PUBLIC_CUSTOMER',
          content: `${form.businessName} is based in ${form.city}. Standard operating hours are ${form.checkInOrOpenTime} to ${form.checkOutOrCloseTime}. Customers can reach us at ${form.supportPhone} or ${form.supportEmail}.`,
        },
        {
          title: 'Products, Services & Pricing',
          sourceType: 'FAQ',
          visibilityScope: 'PUBLIC_CUSTOMER',
          content: `${offeringsText || 'Contact our team for detailed service pricing.'}\n\nKey highlights include: ${amenitiesList}.${
            form.extraNotes.trim() ? `\n\n${form.extraNotes.trim()}` : ''
          }`,
        },
        {
          title: 'Cancellation & Refund Policy',
          sourceType: 'POLICY_DOC',
          visibilityScope: 'PUBLIC_CUSTOMER',
          content: `Eligible orders or bookings can be cancelled or modified free of charge within ${form.freeCancelHours} hours. Approved refunds are processed within 5 to 7 business days after identity verification.`,
        },
        {
          title: 'Internal SOP: Escalation & Supervisor Approval Rules',
          sourceType: 'SOP',
          visibilityScope: 'INTERNAL_AGENT_ONLY',
          content: `Support agents may resolve routine requests directly. Any refund exception or waiver above ${form.currency}${form.supervisorThreshold} must be escalated to the Supervisor Approvals queue.`,
        },
      ];

  return {
    personaTone: form.personaTone,
    systemInstructions: rules.join('\n'),
    documents,
  };
}

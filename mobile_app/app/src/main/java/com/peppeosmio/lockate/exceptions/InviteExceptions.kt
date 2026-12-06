package com.peppeosmio.lockate.exceptions

/** No invite has this link: it expired, was already used or was revoked, or the link is wrong */
class InviteNotFoundException : Exception()

class TooManyRequestsException : Exception()

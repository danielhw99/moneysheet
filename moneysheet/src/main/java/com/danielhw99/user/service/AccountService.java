package com.danielhw99.user.service;
import com.danielhw99.auth.dto.Profile;
import com.danielhw99.auth.security.ActiveAccount;
import com.danielhw99.auth.security.AuthRateLimiter;
import com.danielhw99.auth.service.PasswordPolicy;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
public class AccountService {
 private final com.danielhw99.demo.DemoPolicy demo;
 private final UserRepository users;
 private final PasswordEncoder encoder;
 private final PasswordPolicy policy;
 private final AuthRateLimiter limiter;
 private final EntityManager em;
 private final com.danielhw99.auth.remember.RememberLoginService remember;
 public AccountService(UserRepository users,PasswordEncoder encoder,PasswordPolicy policy,AuthRateLimiter limiter,EntityManager em,com.danielhw99.auth.remember.RememberLoginService remember,com.danielhw99.demo.DemoPolicy demo){this.demo=demo;
  this.users=users;this.encoder=encoder;this.policy=policy;this.limiter=limiter;this.em=em;this.remember=remember;
 }
 private User lock(Long id) {return ActiveAccount.requireCurrent(users.findWithLockingById(id).orElseThrow(()->new ApiException(ErrorCode.UNAUTHENTICATED)));}
 @Transactional public Profile updateNickname(Long id,String nickname) {
  var user=lock(id);
  String value=nickname==null?"":nickname.strip();
  if(value.isEmpty() || value.codePointCount(0,value.length())>50) throw new ApiException(ErrorCode.VALIDATION);
  if(users.countNicknameConflicts(value,id)>0) throw UserUniqueConflict.nickname();
  user.rename(value);
  try {users.flush();}
  catch(org.springframework.dao.DataIntegrityViolationException duplicate) {throw UserUniqueConflict.translate(duplicate);}
  return Profile.from(user);
 }
 @Transactional public void changePassword(Long id,String currentPassword,String newPassword) {
  var user=lock(id);demo.requireAllowed(id);confirm(user,currentPassword);policy.validate(newPassword);user.changePassword(encoder.encode(newPassword));remember.revokeAll(id);
 }
 private void confirm(User user,String password) {
  if(password==null || password.isEmpty() || password.codePointCount(0,password.length())>128) throw new ApiException(ErrorCode.VALIDATION);
  try(var attempt=limiter.beginAttempt(user.getEmailKey())) {
   if(!user.hasPassword() || !encoder.matches(password,user.getPasswordHash())) {attempt.failed();throw new ApiException(ErrorCode.INVALID_CREDENTIALS);}
   attempt.succeeded();
  }
 }
 @Transactional public void deleteConfirmedAccount(Long id,long expectedUserId) {
  if(id.longValue()!=expectedUserId)throw new ApiException(ErrorCode.CONFLICT);
  deleteRecords(lock(id),id);
 }
 @Transactional public void deleteAccount(Long id,String currentPassword) {
  var user=lock(id);confirm(user,currentPassword);deleteRecords(user,id);
 }
 @Transactional public void deleteGoogleAccount(Long id,long version) {
  var user=lock(id);if(user.hasPassword()||user.getSessionVersion()!=version)throw new ApiException(ErrorCode.FORBIDDEN);deleteRecords(user,id);
 }
 private void deleteRecords(User user,Long id) {
  demo.requireAllowed(id);
  em.flush();
  delete("DELETE p FROM fixed_payments p JOIN fixed_budget_items i ON i.id=p.fixed_budget_item_id JOIN monthly_budgets b ON b.id=i.monthly_budget_id WHERE b.user_id=:owner",id);
  for(String table:new String[]{"main_transactions","money_memos","monthly_cash_flows","fixed_budget_items"})
   delete("DELETE c FROM "+table+" c JOIN monthly_budgets b ON b.id=c.monthly_budget_id WHERE b.user_id=:owner",id);
  delete("DELETE FROM daily_balance_checks WHERE user_id=:owner",id);
  delete("DELETE FROM monthly_budgets WHERE user_id=:owner",id);
  delete("DELETE FROM categories WHERE user_id=:owner",id);
  em.createNativeQuery("DELETE FROM email_verifications WHERE email_key=:email").setParameter("email",user.getEmailKey()).executeUpdate();
  em.remove(user);em.flush();
 }
 private void delete(String sql,Long id) {em.createNativeQuery(sql).setParameter("owner",id).executeUpdate();}
}

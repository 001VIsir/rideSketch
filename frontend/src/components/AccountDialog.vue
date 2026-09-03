<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElDialog, ElMessage } from 'element-plus'
import { useRouter } from 'vue-router'
import { login, register } from '../api/auth'
import { errorMessage } from '../utils/format'

const props = defineProps<{ registerMode: boolean }>()
const router = useRouter()
const busy = ref(false)
const error = ref('')
const form = reactive({ username: '', email: '', password: '', nickname: '' })
async function submit() {
  if (busy.value) return
  busy.value = true
  error.value = ''
  try {
    if (props.registerMode) await register(form.username, form.email, form.password, form.nickname)
    await login(form.username, form.password)
    ElMessage.success(props.registerMode ? '账号已创建' : '登录成功')
    router.replace('/map')
  } catch (e) { error.value = errorMessage(e) }
  finally { busy.value = false }
}
</script>
<template>
  <ElDialog :model-value="true" :title="registerMode ? '注册 RideSketch' : '登录 RideSketch'" width="400px" @close="router.replace('/map')">
    <form class="stack" @submit.prevent="submit">
      <label>{{ registerMode ? '用户名' : '用户名或邮箱' }}<input v-model.trim="form.username" required autocomplete="username" minlength="2" :maxlength="registerMode ? 20 : 100"/></label>
      <label v-if="registerMode">邮箱<input v-model.trim="form.email" type="email" required autocomplete="email" maxlength="100"/></label>
      <label>密码<input v-model="form.password" type="password" :autocomplete="registerMode ? 'new-password' : 'current-password'" required minlength="6" maxlength="32"/></label>
      <label v-if="registerMode">昵称<input v-model.trim="form.nickname" placeholder="选填" maxlength="30"/></label>
      <p class="warning" v-if="error" role="alert">{{ error }}</p>
      <button class="primary" :disabled="busy">{{ registerMode ? '注册并登录' : '登录' }}</button>
      <router-link class="link" :to="registerMode ? '/login' : '/register'">{{ registerMode ? '已有账号？去登录' : '还没有账号？去注册' }}</router-link>
    </form>
  </ElDialog>
</template>
